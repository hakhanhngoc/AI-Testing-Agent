package com.fpt.nova.playwright.dto;

import com.fpt.nova.playwright.PlaywrightTest;
import com.fpt.nova.playwright.model.PlaywrightTestStatus;

import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;

/**
 * List-row DTO for the Playwright tests page (US-4.2). Excludes the full
 * JSON payload to keep paginated responses small — caller fetches detail
 * by id when they want to view/edit.
 */
public record PlaywrightTestSummary(
        UUID id,
        UUID testCaseId,
        String testCaseTitle,
        UUID scenarioId,
        String scenarioTitle,
        String schemaVersion,
        String testSuite,
        int testCount,
        PlaywrightTestStatus status,
        int version,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt
) {
    public static PlaywrightTestSummary from(PlaywrightTest pw) {
        var tc = pw.getTestCase();
        var scenario = tc != null ? tc.getScenario() : null;
        Map<String, Object> json = pw.getJsonContent();
        String suite = json != null ? (String) json.getOrDefault("testSuite", null) : null;
        int testCount = 0;
        if (json != null && json.get("tests") instanceof java.util.List<?> list) {
            testCount = list.size();
        }
        return new PlaywrightTestSummary(
                pw.getId(),
                tc != null ? tc.getId() : null,
                tc != null ? tc.getTitle() : null,
                scenario != null ? scenario.getId() : null,
                scenario != null ? scenario.getTitle() : null,
                pw.getSchemaVersion(),
                suite,
                testCount,
                pw.getStatus(),
                pw.getVersion(),
                pw.getCreatedAt(),
                pw.getUpdatedAt()
        );
    }
}
