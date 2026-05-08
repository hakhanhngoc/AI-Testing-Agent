package com.fpt.nova.execution.dto;

import com.fpt.nova.execution.TestResult;
import com.fpt.nova.execution.model.TestResultStatus;

import java.time.OffsetDateTime;
import java.util.UUID;

/** Single row inside an ExecutionDetail.results list (US-5.3). */
public record TestResultRow(
        UUID id,
        UUID executionId,
        UUID testCaseId,
        String testCaseTitle,
        TestResultStatus status,
        Integer failedStepOrder,
        String errorMessage,
        String screenshotUrl,
        String reviewStatus,
        OffsetDateTime createdAt
) {
    public static TestResultRow from(TestResult r) {
        return new TestResultRow(
                r.getId(),
                r.getExecution() != null ? r.getExecution().getId() : null,
                r.getTestCase() != null ? r.getTestCase().getId() : null,
                r.getTestCase() != null ? r.getTestCase().getTitle() : null,
                r.getStatus(),
                r.getFailedStepOrder(),
                r.getErrorMessage(),
                r.getScreenshotUrl(),
                r.getReviewStatus(),
                r.getCreatedAt()
        );
    }
}
