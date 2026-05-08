package com.fpt.nova.scenario;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fpt.nova.common.exception.ApiException;
import com.fpt.nova.common.httpclient.AiAgentsClient;
import com.fpt.nova.scenario.dto.ScenarioGenerateResponse;
import com.fpt.nova.scenario.dto.ScenarioGenerateResponse.CodeMapSummary;
import com.fpt.nova.scenario.dto.ScenarioSummary;
import com.fpt.nova.scenario.model.*;
import com.fpt.nova.source.SourceCodeUpload;
import com.fpt.nova.source.SourceCodeUploadRepository;
import com.fpt.nova.usage.ActionTrackingService;
import com.fpt.nova.usage.model.ActionType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Orchestrates the A1→A2 scenario generation flow (Sprint 1 mock, Sprint 2 real).
 *
 * Contract:
 *   1. Create user_action (SCENARIO_GENERATE).
 *   2. Ask ai-agents to analyze source → CodeMap.
 *   3. Ask ai-agents to generate scenarios from that CodeMap.
 *   4. Persist TestScenario rows, status = DRAFT, generatedBy = AI.
 *   5. Complete the user_action (token totals aggregated from llm_audit).
 *
 * Uses the same action id for both A1 and A2 so the Usage page drill-down
 * shows two distinct LLM calls under one user action — exactly the
 * hierarchy promised in §9.3.1.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ScenarioGenerationService {

    private final TestScenarioRepository scenarioRepository;
    private final SourceCodeUploadRepository sourceRepository;
    private final AiAgentsClient aiAgentsClient;
    private final ActionTrackingService tracking;
    private final ObjectMapper mapper;

    @Transactional
    public ScenarioGenerateResponse generate(UUID sourceUploadId,
                                             String targetModule,
                                             UUID userId,
                                             String clientIp,
                                             String userAgent) {
        SourceCodeUpload upload = sourceRepository.findById(sourceUploadId).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "source_upload_not_found",
                        "Source upload not found: " + sourceUploadId));

        UUID actionId = tracking.startAction(
                userId,
                ActionType.SCENARIO_GENERATE,
                "source_code_upload",
                upload.getId(),
                clientIp,
                userAgent
        );

        try {
            // --- A1 --------------------------------------------------------
            Map<String, Object> a1Response = aiAgentsClient.analyzeSource(
                    upload.getId(),
                    upload.getSourceRootPath(),
                    targetModule,
                    actionId
            );
            @SuppressWarnings("unchecked")
            Map<String, Object> codeMap = (Map<String, Object>) a1Response.getOrDefault("codeMap", Map.of());

            // --- A2 scenarios ---------------------------------------------
            Map<String, Object> a2Response = aiAgentsClient.generateScenarios(
                    codeMap, targetModule, actionId
            );
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> rawScenarios =
                    (List<Map<String, Object>>) a2Response.getOrDefault("scenarios", List.of());

            // --- Persist --------------------------------------------------
            List<TestScenario> saved = new ArrayList<>(rawScenarios.size());
            for (Map<String, Object> raw : rawScenarios) {
                TestScenario entity = toEntity(raw, userId);
                saved.add(scenarioRepository.save(entity));
            }

            tracking.complete(actionId);

            List<ScenarioSummary> summaries = saved.stream().map(ScenarioSummary::from).toList();
            return new ScenarioGenerateResponse(
                    actionId,
                    saved.size(),
                    codeMapSummary(codeMap),
                    summaries
            );
        } catch (RuntimeException e) {
            tracking.fail(actionId, e.getMessage());
            throw e;
        }
    }

    // ---------------------------------------------------------------------

    private TestScenario toEntity(Map<String, Object> raw, UUID userId) {
        String title = str(raw, "title");
        String module = str(raw, "module");
        ScenarioType type = enumValue(ScenarioType.class, str(raw, "type"), ScenarioType.HAPPY_PATH);
        ScenarioPriority priority = enumValue(ScenarioPriority.class, str(raw, "priority"), ScenarioPriority.P2);
        PrioritySource ps = enumValue(PrioritySource.class, str(raw, "prioritySource"), PrioritySource.AI);
        ScenarioConfidence confidence = enumValueNullable(ScenarioConfidence.class, str(raw, "confidence"));

        @SuppressWarnings("unchecked")
        List<String> signals = raw.get("prioritySignals") instanceof List<?> l
                ? ((List<Object>) l).stream().map(Object::toString).toList()
                : List.of();

        return TestScenario.builder()
                .title(title != null ? title : "(untitled)")
                .titleHash(sha256((module == null ? "" : module) + "|" + title))
                .description(str(raw, "description"))
                .module(module)
                .type(type)
                .priority(priority)
                .prioritySource(ps)
                .prioritySignals(signals)
                .confidence(confidence)
                .confidenceReason(str(raw, "confidenceReason"))
                .status(ScenarioStatus.DRAFT)
                .sourceFilePath(str(raw, "sourceFilePath"))
                .sourceFunction(str(raw, "sourceFunction"))
                .generatedBy(GeneratedBy.AI)
                .version(1)
                .createdBy(userId)
                .build();
    }

    private CodeMapSummary codeMapSummary(Map<String, Object> codeMap) {
        boolean mock = Boolean.TRUE.equals(codeMap.get("_mock"));
        int modules    = sizeOf(codeMap, "modules");
        int endpoints  = sizeOf(codeMap, "endpoints");
        int components = sizeOf(codeMap, "components");
        return new CodeMapSummary(modules, endpoints, components, mock);
    }

    private static int sizeOf(Map<String, Object> map, String key) {
        Object v = map.get(key);
        return v instanceof List<?> list ? list.size() : 0;
    }

    private static String str(Map<String, Object> map, String key) {
        Object v = map.get(key);
        return v == null ? null : v.toString();
    }

    private static <E extends Enum<E>> E enumValue(Class<E> cls, String raw, E fallback) {
        if (raw == null || raw.isBlank()) return fallback;
        try { return Enum.valueOf(cls, raw.toUpperCase()); }
        catch (IllegalArgumentException e) { return fallback; }
    }

    private static <E extends Enum<E>> E enumValueNullable(Class<E> cls, String raw) {
        if (raw == null || raw.isBlank()) return null;
        try { return Enum.valueOf(cls, raw.toUpperCase()); }
        catch (IllegalArgumentException e) { return null; }
    }

    private static String sha256(String s) {
        try {
            var md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(s.getBytes()));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
