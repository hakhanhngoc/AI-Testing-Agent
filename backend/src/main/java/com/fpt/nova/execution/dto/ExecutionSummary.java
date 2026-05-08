package com.fpt.nova.execution.dto;

import com.fpt.nova.execution.TestExecution;
import com.fpt.nova.execution.model.ExecutionStatus;
import com.fpt.nova.execution.model.RunMode;

import java.time.OffsetDateTime;
import java.util.UUID;

/** List-row DTO for the Results page (US-5.1, US-5.2). */
public record ExecutionSummary(
        UUID id,
        UUID playwrightTestId,
        UUID testCaseId,
        String testCaseTitle,
        UUID scenarioId,
        String scenarioTitle,
        ExecutionStatus status,
        RunMode runMode,
        String browserType,
        OffsetDateTime startedAt,
        OffsetDateTime completedAt,
        Long durationMs,
        UUID dispatchedBy,
        OffsetDateTime createdAt
) {
    public static ExecutionSummary from(TestExecution e) {
        var pw = e.getPlaywrightTest();
        var tc = pw != null ? pw.getTestCase() : null;
        var scenario = tc != null ? tc.getScenario() : null;
        return new ExecutionSummary(
                e.getId(),
                pw != null ? pw.getId() : null,
                tc != null ? tc.getId() : null,
                tc != null ? tc.getTitle() : null,
                scenario != null ? scenario.getId() : null,
                scenario != null ? scenario.getTitle() : null,
                e.getStatus(),
                e.getRunMode(),
                e.getBrowserType(),
                e.getStartedAt(),
                e.getCompletedAt(),
                e.getDurationMs(),
                e.getDispatchedBy(),
                e.getCreatedAt()
        );
    }
}
