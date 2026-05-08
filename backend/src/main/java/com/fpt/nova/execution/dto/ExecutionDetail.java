package com.fpt.nova.execution.dto;

import com.fpt.nova.execution.TestExecution;
import com.fpt.nova.execution.model.ExecutionStatus;
import com.fpt.nova.execution.model.RunMode;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** Full execution record + child test_results for the failure drill-down (US-5.3). */
public record ExecutionDetail(
        UUID id,
        UUID playwrightTestId,
        String playwrightTestSuite,
        UUID testCaseId,
        String testCaseTitle,
        UUID scenarioId,
        String scenarioTitle,
        ExecutionStatus status,
        RunMode runMode,
        String browserType,
        Integer viewportW,
        Integer viewportH,
        OffsetDateTime startedAt,
        OffsetDateTime completedAt,
        Long durationMs,
        String logsUrl,
        String traceUrl,
        String videoUrl,
        UUID dispatchedBy,
        UUID pipelineRunId,
        OffsetDateTime createdAt,
        List<TestResultRow> results
) {
    public static ExecutionDetail from(TestExecution e, List<TestResultRow> results) {
        var pw = e.getPlaywrightTest();
        var tc = pw != null ? pw.getTestCase() : null;
        var scenario = tc != null ? tc.getScenario() : null;
        String suite = null;
        if (pw != null && pw.getJsonContent() != null) {
            Object s = pw.getJsonContent().get("testSuite");
            if (s instanceof String str) suite = str;
        }
        return new ExecutionDetail(
                e.getId(),
                pw != null ? pw.getId() : null,
                suite,
                tc != null ? tc.getId() : null,
                tc != null ? tc.getTitle() : null,
                scenario != null ? scenario.getId() : null,
                scenario != null ? scenario.getTitle() : null,
                e.getStatus(),
                e.getRunMode(),
                e.getBrowserType(),
                e.getViewportW(),
                e.getViewportH(),
                e.getStartedAt(),
                e.getCompletedAt(),
                e.getDurationMs(),
                e.getLogsUrl(),
                e.getTraceUrl(),
                e.getVideoUrl(),
                e.getDispatchedBy(),
                e.getPipelineRunId(),
                e.getCreatedAt(),
                results
        );
    }
}
