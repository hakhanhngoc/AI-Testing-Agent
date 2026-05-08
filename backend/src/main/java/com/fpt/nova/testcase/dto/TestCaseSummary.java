package com.fpt.nova.testcase.dto;

import com.fpt.nova.scenario.model.GeneratedBy;
import com.fpt.nova.testcase.TestCase;
import com.fpt.nova.testcase.model.TestCasePriority;
import com.fpt.nova.testcase.model.TestCaseStatus;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Lightweight row for the Test Cases table (US-2.1).
 *
 * Includes parent scenario id / title / module so the grouped view (US AC
 * "grouped by scenario") can render without a second API hit per row.
 */
public record TestCaseSummary(
        UUID id,
        UUID scenarioId,
        String scenarioTitle,
        String scenarioModule,
        String title,
        TestCasePriority priority,
        TestCaseStatus status,
        GeneratedBy generatedBy,
        int version,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt
) {
    public static TestCaseSummary from(TestCase tc) {
        var scenario = tc.getScenario();
        return new TestCaseSummary(
                tc.getId(),
                scenario != null ? scenario.getId() : null,
                scenario != null ? scenario.getTitle() : null,
                scenario != null ? scenario.getModule() : null,
                tc.getTitle(),
                tc.getPriority(),
                tc.getStatus(),
                tc.getGeneratedBy(),
                tc.getVersion(),
                tc.getCreatedAt(),
                tc.getUpdatedAt()
        );
    }
}
