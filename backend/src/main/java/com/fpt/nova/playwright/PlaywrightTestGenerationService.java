package com.fpt.nova.playwright;

import com.fpt.nova.common.exception.ApiException;
import com.fpt.nova.common.httpclient.AiAgentsClient;
import com.fpt.nova.playwright.dto.PlaywrightGenerateResponse;
import com.fpt.nova.playwright.dto.PlaywrightTestDetail;
import com.fpt.nova.playwright.model.PlaywrightTestStatus;
import com.fpt.nova.testcase.TestCase;
import com.fpt.nova.testcase.TestCaseRepository;
import com.fpt.nova.usage.ActionTrackingService;
import com.fpt.nova.usage.model.ActionType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Orchestrates A3 Playwright JSON generation (US-4.1).
 *
 * Pre-conditions enforced here:
 * <ul>
 *   <li>Test case must exist.</li>
 *   <li>Test case parent scenario must be {@code APPROVED} (same gate as
 *       US-2.2 — you can't generate Playwright code for a scenario the
 *       team hasn't agreed on yet).</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PlaywrightTestGenerationService {

    private final PlaywrightTestRepository playwrightRepository;
    private final TestCaseRepository testCaseRepository;
    private final AiAgentsClient aiAgentsClient;
    private final ActionTrackingService tracking;

    @Transactional
    public PlaywrightGenerateResponse generate(UUID testCaseId,
                                               String baseUrl,
                                               UUID userId,
                                               String clientIp,
                                               String userAgent) {
        TestCase tc = testCaseRepository.findById(testCaseId).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "test_case_not_found",
                        "Test case not found: " + testCaseId));

        var scenario = tc.getScenario();
        if (scenario == null
                || scenario.getStatus() != com.fpt.nova.scenario.model.ScenarioStatus.APPROVED) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "scenario_not_approved",
                    "Parent scenario must be Approved to generate Playwright JSON (current: "
                            + (scenario == null ? "null" : scenario.getStatus()) + ")");
        }

        UUID actionId = tracking.startAction(
                userId,
                ActionType.PLAYWRIGHT_GENERATE,
                "test_case",
                tc.getId(),
                clientIp,
                userAgent
        );

        try {
            Map<String, Object> testCaseCtx = testCaseContext(tc);
            Map<String, Object> resp = aiAgentsClient.generatePlaywrightJson(
                    tc.getId(), baseUrl, testCaseCtx, actionId);

            @SuppressWarnings("unchecked")
            Map<String, Object> json =
                    (Map<String, Object>) resp.get("playwrightJson");
            if (json == null || json.isEmpty()) {
                throw new ApiException(HttpStatus.BAD_GATEWAY, "ai_agents_failed",
                        "A3 returned empty playwrightJson");
            }

            // Validate before saving so we never persist junk into jsonb.
            PlaywrightSchemaValidator.validate(json);

            var saved = playwrightRepository.save(PlaywrightTest.builder()
                    .testCase(tc)
                    .schemaVersion((String) json.getOrDefault("schemaVersion", "0.1"))
                    .jsonContent(json)
                    .status(PlaywrightTestStatus.GENERATED)
                    .build());

            tracking.complete(actionId);

            return new PlaywrightGenerateResponse(
                    actionId,
                    tc.getId(),
                    saved.getId(),
                    PlaywrightTestDetail.from(saved)
            );
        } catch (RuntimeException e) {
            tracking.fail(actionId, e.getMessage());
            throw e;
        }
    }

    // ---------------------------------------------------------------------

    private static Map<String, Object> testCaseContext(TestCase tc) {
        var m = new LinkedHashMap<String, Object>();
        m.put("id", tc.getId().toString());
        m.put("title", tc.getTitle());
        m.put("precondition", tc.getPrecondition());
        m.put("priority", tc.getPriority() != null ? tc.getPriority().name() : null);
        var scenario = tc.getScenario();
        if (scenario != null) {
            var s = new LinkedHashMap<String, Object>();
            s.put("id", scenario.getId().toString());
            s.put("title", scenario.getTitle());
            s.put("module", scenario.getModule());
            s.put("description", scenario.getDescription());
            s.put("sourceFilePath", scenario.getSourceFilePath());
            s.put("sourceFunction", scenario.getSourceFunction());
            m.put("scenario", s);
        }
        return m;
    }
}
