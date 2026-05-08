package com.fpt.nova.pipeline;

import com.fpt.nova.common.exception.ApiException;
import com.fpt.nova.execution.ExecutionService;
import com.fpt.nova.execution.dto.ExecutionDetail;
import com.fpt.nova.pipeline.dto.FullPipelineRequest;
import com.fpt.nova.pipeline.dto.FullPipelineResponse;
import com.fpt.nova.playwright.PlaywrightTestGenerationService;
import com.fpt.nova.playwright.dto.PlaywrightGenerateResponse;
import com.fpt.nova.scenario.ScenarioGenerationService;
import com.fpt.nova.scenario.TestScenario;
import com.fpt.nova.scenario.TestScenarioRepository;
import com.fpt.nova.scenario.dto.ScenarioGenerateResponse;
import com.fpt.nova.scenario.model.ScenarioStatus;
import com.fpt.nova.testcase.TestCaseGenerationService;
import com.fpt.nova.testcase.dto.TestCaseGenerateResponse;
import com.fpt.nova.testcase.dto.TestCaseSummary;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Generate &amp; Run Full Pipeline (US-4.12).
 *
 * One-click chain: A1 source analysis → A2 scenarios → auto-approve the
 * first scenario → A2 test cases → A3 Playwright JSON → dispatch to runner.
 *
 * Auto-approval is intentional for the demo flow (image 14.01.33 — the
 * "Run Full Pipeline" button explicitly bypasses the manual review gate).
 * Each sub-step still opens its own user_action so token usage is
 * attributed correctly per stage in the §9.3 hierarchy.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FullPipelineService {

    private final ScenarioGenerationService scenarioGenerationService;
    private final TestCaseGenerationService testCaseGenerationService;
    private final PlaywrightTestGenerationService playwrightGenerationService;
    private final ExecutionService executionService;
    private final TestScenarioRepository scenarioRepository;

    @Transactional
    public FullPipelineResponse run(FullPipelineRequest req,
                                    UUID userId,
                                    String clientIp,
                                    String userAgent) {
        if (req.sourceUploadId() == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "missing_source",
                    "sourceUploadId is required");
        }
        if (req.baseUrl() == null || !req.baseUrl().matches("^https?://.+")) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_base_url",
                    "baseUrl must start with http:// or https://");
        }

        List<String> stages = new ArrayList<>();
        stages.add("scenario_generate.start");

        // --- 1. A1 + A2 scenario generation -----------------------------
        ScenarioGenerateResponse scenarios = scenarioGenerationService.generate(
                req.sourceUploadId(),
                req.targetModule(),
                userId,
                clientIp,
                userAgent
        );
        stages.add("scenario_generate.ok=" + scenarios.scenariosCreated());
        if (scenarios.scenarios() == null || scenarios.scenarios().isEmpty()) {
            return FullPipelineResponse.partial(
                    scenarios, null, null, null, stages,
                    "A2 returned no scenarios");
        }

        // --- 2. Auto-approve the first scenario -------------------------
        UUID scenarioId = scenarios.scenarios().get(0).id();
        TestScenario scenario = scenarioRepository.findById(scenarioId).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "scenario_not_found",
                        "Scenario not found after generation: " + scenarioId));
        scenario.setStatus(ScenarioStatus.APPROVED);
        scenarioRepository.save(scenario);
        stages.add("scenario_auto_approved=" + scenarioId);

        // --- 3. A2 test case generation --------------------------------
        TestCaseGenerateResponse testCases = testCaseGenerationService.generate(
                scenarioId, userId, clientIp, userAgent);
        stages.add("testcase_generate.ok=" + testCases.testCasesCreated());
        if (testCases.testCases() == null || testCases.testCases().isEmpty()) {
            return FullPipelineResponse.partial(
                    scenarios, testCases, null, null, stages,
                    "A2 returned no test cases");
        }

        // --- 4. A3 Playwright JSON for the first test case --------------
        TestCaseSummary firstTc = testCases.testCases().get(0);
        PlaywrightGenerateResponse playwright = playwrightGenerationService.generate(
                firstTc.id(), req.baseUrl(), userId, clientIp, userAgent);
        stages.add("playwright_generate.ok=" + playwright.playwrightTestId());

        // --- 5. Dispatch to runner --------------------------------------
        ExecutionDetail execution = executionService.dispatch(
                playwright.playwrightTestId(), null, userId, clientIp, userAgent);
        stages.add("dispatch.status=" + execution.status());

        return FullPipelineResponse.complete(
                scenarios, testCases, playwright, execution, stages);
    }
}
