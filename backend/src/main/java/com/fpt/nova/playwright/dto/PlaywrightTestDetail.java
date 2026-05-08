package com.fpt.nova.playwright.dto;

import com.fpt.nova.playwright.PlaywrightTest;
import com.fpt.nova.playwright.model.PlaywrightTestStatus;

import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;

/**
 * Full Playwright test record including the JSON payload (US-4.2 viewer +
 * US-4.3 editor source-of-truth).
 */
public record PlaywrightTestDetail(
        UUID id,
        UUID testCaseId,
        String testCaseTitle,
        UUID scenarioId,
        String scenarioTitle,
        String schemaVersion,
        Map<String, Object> jsonContent,
        String scriptContent,
        PlaywrightTestStatus status,
        int version,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt
) {
    public static PlaywrightTestDetail from(PlaywrightTest pw) {
        var tc = pw.getTestCase();
        var scenario = tc != null ? tc.getScenario() : null;
        return new PlaywrightTestDetail(
                pw.getId(),
                tc != null ? tc.getId() : null,
                tc != null ? tc.getTitle() : null,
                scenario != null ? scenario.getId() : null,
                scenario != null ? scenario.getTitle() : null,
                pw.getSchemaVersion(),
                pw.getJsonContent(),
                pw.getScriptContent(),
                pw.getStatus(),
                pw.getVersion(),
                pw.getCreatedAt(),
                pw.getUpdatedAt()
        );
    }
}
