package com.fpt.nova.common.httpclient;

import com.fpt.nova.common.config.NovaProperties;
import com.fpt.nova.common.exception.ApiException;
import com.fpt.nova.settings.dto.TestLlmResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Typed client for the ai-agents FastAPI service. Propagates X-User-Action-ID
 * so every LLM call fires a tagged llm_audit row (see docs/token-tracking.md).
 *
 * The action id is REQUIRED — callers must create a user_actions row first
 * via ActionTrackingService.startAction() before invoking this client. That
 * invariant (§9.3) is enforced here rather than in Python so a missing id
 * surfaces as a 500 at the boundary and not as an orphaned audit row.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AiAgentsClient {

    private static final String HDR_ACTION = "X-User-Action-ID";
    private static final ParameterizedTypeReference<Map<String, Object>> MAP_TYPE =
            new ParameterizedTypeReference<>() {};

    private final NovaProperties props;
    private WebClient client;

    private WebClient webClient() {
        if (client == null) {
            client = WebClient.builder()
                    .baseUrl(props.getAiAgents().getBaseUrl())
                    .defaultHeader("Accept", MediaType.APPLICATION_JSON_VALUE)
                    // CodeMap payloads can be big; lift the default 256 KB cap.
                    .codecs(c -> c.defaultCodecs().maxInMemorySize(16 * 1024 * 1024))
                    .build();
        }
        return client;
    }

    // ---------------------------------------------------------------------
    // Settings [Test LLM]
    // ---------------------------------------------------------------------

    public TestLlmResponse testLlm(String agent, UUID userActionId) {
        Objects.requireNonNull(userActionId,
                "userActionId must be set before calling ai-agents (§9.3 invariant)");
        try {
            return webClient().post()
                    .uri("/llm/test")
                    .header(HDR_ACTION, userActionId.toString())
                    .bodyValue(Map.of("agent", agent))
                    .retrieve()
                    .onStatus(s -> s.value() == 401 || s.value() == 403,
                            r -> Mono.error(new ApiException(HttpStatus.BAD_GATEWAY, "ai_agents_auth",
                                    "AI agents service rejected the call")))
                    .bodyToMono(TestLlmResponse.class)
                    .timeout(Duration.ofSeconds(Math.min(120, props.getAiAgents().getTimeoutSeconds())))
                    .block();
        } catch (Exception e) {
            log.warn("ai-agents /llm/test failed for {}: {}", agent, e.getMessage());
            return new TestLlmResponse(
                    false, agent, null, null, null, null, null,
                    "ai_agents_unreachable", e.getMessage()
            );
        }
    }

    // ---------------------------------------------------------------------
    // A1 Source code analysis
    // ---------------------------------------------------------------------

    /** Returns { codeMap, provider, model }. */
    public Map<String, Object> analyzeSource(UUID sourceUploadId,
                                             String sourceRootPath,
                                             String targetModule,
                                             UUID userActionId) {
        Objects.requireNonNull(userActionId, "userActionId required");
        var body = new HashMap<String, Object>();
        body.put("source_upload_id", sourceUploadId != null ? sourceUploadId.toString() : null);
        body.put("source_root_path", sourceRootPath);
        if (targetModule != null) body.put("target_module", targetModule);

        return callAiAgents("/agents/a1/analyze", body, userActionId);
    }

    // ---------------------------------------------------------------------
    // A2 Scenario generation
    // ---------------------------------------------------------------------

    /** Returns { scenarios: [...], provider, model }. */
    public Map<String, Object> generateScenarios(Map<String, Object> codeMap,
                                                 String targetModule,
                                                 UUID userActionId) {
        Objects.requireNonNull(userActionId, "userActionId required");
        var body = new HashMap<String, Object>();
        body.put("code_map", codeMap);
        if (targetModule != null) body.put("target_module", targetModule);

        return callAiAgents("/agents/a2/scenarios", body, userActionId);
    }

    /** Returns { testCases: [...], droppedCount, provider, model }. */
    public Map<String, Object> generateTestCases(UUID scenarioId,
                                                 Map<String, Object> scenarioContext,
                                                 UUID userActionId) {
        Objects.requireNonNull(userActionId, "userActionId required");
        var body = new HashMap<String, Object>();
        body.put("scenario_id", scenarioId.toString());
        body.put("scenario", scenarioContext);
        return callAiAgents("/agents/a2/testcases", body, userActionId);
    }

    // ---------------------------------------------------------------------
    // A3 Playwright JSON generation
    // ---------------------------------------------------------------------

    /** Returns { playwrightJson: {...v0.1 payload...}, provider, model }. */
    public Map<String, Object> generatePlaywrightJson(UUID testCaseId,
                                                      String baseUrl,
                                                      Map<String, Object> testCaseContext,
                                                      UUID userActionId) {
        Objects.requireNonNull(userActionId, "userActionId required");
        var body = new HashMap<String, Object>();
        body.put("testcase_id", testCaseId.toString());
        body.put("base_url", baseUrl);
        body.put("test_case", testCaseContext);
        return callAiAgents("/agents/a3/playwright", body, userActionId);
    }

    // ---------------------------------------------------------------------
    // A4 Code Fix Suggestion
    // ---------------------------------------------------------------------

    /**
     * Returns {@code { fix: { failureCategory, sourceFilePath, lineRangeStart,
     * lineRangeEnd, originalCode, suggestedCode, explanation, patchContent },
     * provider, model }}.
     *
     * <p>The {@code failureContext} dict is the only signal A4 uses for the
     * mock provider; in Sprint 5 it will be combined with a snippet of the
     * actual source file pulled from MinIO.
     */
    public Map<String, Object> suggestFix(UUID testResultId,
                                          Map<String, Object> failureContext,
                                          UUID userActionId) {
        Objects.requireNonNull(userActionId, "userActionId required");
        var body = new HashMap<String, Object>();
        body.put("test_result_id", testResultId.toString());
        body.put("failure_context", failureContext != null ? failureContext : Map.of());
        return callAiAgents("/agents/a4/fix", body, userActionId);
    }

    // ---------------------------------------------------------------------

    private Map<String, Object> callAiAgents(String path, Object body, UUID userActionId) {
        try {
            Map<String, Object> raw = webClient().post()
                    .uri(path)
                    .header(HDR_ACTION, userActionId.toString())
                    .bodyValue(body)
                    .retrieve()
                    .bodyToMono(MAP_TYPE)
                    .timeout(Duration.ofSeconds(props.getAiAgents().getTimeoutSeconds()))
                    .block();
            return raw == null ? Map.of() : raw;
        } catch (WebClientResponseException wcre) {
            log.warn("ai-agents {} returned {}: {}", path,
                    wcre.getStatusCode(), wcre.getResponseBodyAsString());
            throw new ApiException(HttpStatus.BAD_GATEWAY, "ai_agents_failed",
                    "AI agents rejected " + path + ": " + wcre.getResponseBodyAsString());
        } catch (Exception e) {
            log.warn("ai-agents {} failed: {}", path, e.getMessage());
            throw new ApiException(HttpStatus.BAD_GATEWAY, "ai_agents_unreachable",
                    "AI agents service unreachable: " + e.getMessage());
        }
    }
}
