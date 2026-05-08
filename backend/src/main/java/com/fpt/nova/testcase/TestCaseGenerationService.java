package com.fpt.nova.testcase;

import com.fpt.nova.common.exception.ApiException;
import com.fpt.nova.common.httpclient.AiAgentsClient;
import com.fpt.nova.scenario.TestScenario;
import com.fpt.nova.scenario.TestScenarioRepository;
import com.fpt.nova.scenario.model.GeneratedBy;
import com.fpt.nova.scenario.model.ScenarioStatus;
import com.fpt.nova.testcase.dto.TestCaseGenerateResponse;
import com.fpt.nova.testcase.dto.TestCaseSummary;
import com.fpt.nova.testcase.model.TestCasePriority;
import com.fpt.nova.testcase.model.TestCaseStatus;
import com.fpt.nova.usage.ActionTrackingService;
import com.fpt.nova.usage.model.ActionType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Orchestrates A2 test case generation (US-2.2).
 *
 * Hard rule: only scenarios with {@code status = APPROVED} may proceed
 * (flow image 14.01.33 + WBS AC). Anything else returns 422 with a
 * descriptive error so the FE can show the inline warning per AC.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TestCaseGenerationService {

    private final TestCaseRepository testCaseRepository;
    private final TestScenarioRepository scenarioRepository;
    private final AiAgentsClient aiAgentsClient;
    private final ActionTrackingService tracking;

    @Transactional
    public TestCaseGenerateResponse generate(UUID scenarioId,
                                             UUID userId,
                                             String clientIp,
                                             String userAgent) {
        TestScenario scenario = scenarioRepository.findById(scenarioId).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "scenario_not_found",
                        "Scenario not found: " + scenarioId));

        if (scenario.getStatus() != ScenarioStatus.APPROVED) {
            // 422 not 400 — request is well-formed, the resource is in the wrong state.
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "scenario_not_approved",
                    "Only Approved scenarios can generate test cases (current: "
                            + scenario.getStatus() + ")");
        }

        UUID actionId = tracking.startAction(
                userId,
                ActionType.TESTCASE_GENERATE,
                "test_scenario",
                scenario.getId(),
                clientIp,
                userAgent
        );

        try {
            Map<String, Object> scenarioCtx = scenarioContext(scenario);
            Map<String, Object> resp = aiAgentsClient.generateTestCases(
                    scenario.getId(), scenarioCtx, actionId);

            @SuppressWarnings("unchecked")
            List<Map<String, Object>> raw =
                    (List<Map<String, Object>>) resp.getOrDefault("testCases", List.of());
            int dropped = ((Number) resp.getOrDefault("droppedCount", 0)).intValue();

            List<TestCase> saved = new ArrayList<>(raw.size());
            for (Map<String, Object> tc : raw) {
                saved.add(testCaseRepository.save(toEntity(tc, scenario, userId)));
            }

            tracking.complete(actionId);

            List<TestCaseSummary> summaries = saved.stream().map(TestCaseSummary::from).toList();
            return new TestCaseGenerateResponse(
                    actionId,
                    scenario.getId(),
                    saved.size(),
                    dropped,
                    summaries
            );
        } catch (RuntimeException e) {
            tracking.fail(actionId, e.getMessage());
            throw e;
        }
    }

    // ---------------------------------------------------------------------

    private TestCase toEntity(Map<String, Object> raw, TestScenario scenario, UUID userId) {
        String title = str(raw, "title");
        String precondition = str(raw, "precondition");
        TestCasePriority priority = enumValue(TestCasePriority.class,
                str(raw, "priority"), TestCasePriority.MEDIUM);
        GeneratedBy generatedBy = enumValue(GeneratedBy.class,
                str(raw, "generatedBy"), GeneratedBy.AI);

        return TestCase.builder()
                .scenario(scenario)
                .title(title != null ? title : "(untitled)")
                .precondition(precondition)
                .priority(priority)
                .status(TestCaseStatus.DRAFT)
                .generatedBy(generatedBy)
                .version(1)
                .createdBy(userId)
                .build();
    }

    private static Map<String, Object> scenarioContext(TestScenario s) {
        // Flat dict the Python side feeds into the prompt. Keep only fields
        // that meaningfully condition the test case output.
        var m = new LinkedHashMap<String, Object>();
        m.put("id", s.getId().toString());
        m.put("title", s.getTitle());
        m.put("description", s.getDescription());
        m.put("module", s.getModule());
        m.put("type", s.getType() != null ? s.getType().name() : null);
        m.put("priority", s.getPriority() != null ? s.getPriority().name() : null);
        m.put("sourceFilePath", s.getSourceFilePath());
        m.put("sourceFunction", s.getSourceFunction());
        return m;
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
}
