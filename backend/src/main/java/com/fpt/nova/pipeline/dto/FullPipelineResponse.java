package com.fpt.nova.pipeline.dto;

import com.fpt.nova.execution.dto.ExecutionDetail;
import com.fpt.nova.playwright.dto.PlaywrightGenerateResponse;
import com.fpt.nova.scenario.dto.ScenarioGenerateResponse;
import com.fpt.nova.testcase.dto.TestCaseGenerateResponse;

import java.util.List;

/**
 * Aggregate response for the Full Pipeline flow (US-4.12). Either every
 * stage succeeded ({@code complete=true}) or the chain stopped midway and
 * the caller should display the partial result + reason.
 *
 * The {@code stages} list is a chronological audit trail of every stage
 * boundary, useful for the UI to render a timeline.
 */
public record FullPipelineResponse(
        boolean complete,
        String stoppedReason,
        ScenarioGenerateResponse scenarios,
        TestCaseGenerateResponse testCases,
        PlaywrightGenerateResponse playwright,
        ExecutionDetail execution,
        List<String> stages
) {
    public static FullPipelineResponse complete(
            ScenarioGenerateResponse scenarios,
            TestCaseGenerateResponse testCases,
            PlaywrightGenerateResponse playwright,
            ExecutionDetail execution,
            List<String> stages
    ) {
        return new FullPipelineResponse(true, null, scenarios, testCases, playwright, execution, stages);
    }

    public static FullPipelineResponse partial(
            ScenarioGenerateResponse scenarios,
            TestCaseGenerateResponse testCases,
            PlaywrightGenerateResponse playwright,
            ExecutionDetail execution,
            List<String> stages,
            String stoppedReason
    ) {
        return new FullPipelineResponse(false, stoppedReason, scenarios, testCases, playwright, execution, stages);
    }
}
