package com.fpt.nova.playwright.dto;

import java.util.UUID;

/**
 * Response of {@code POST /api/playwright/generate}. The full JSON payload
 * is in {@code playwrightTest.jsonContent} so the FE can immediately render
 * the Monaco viewer without a second round-trip.
 */
public record PlaywrightGenerateResponse(
        UUID userActionId,
        UUID testCaseId,
        UUID playwrightTestId,
        PlaywrightTestDetail playwrightTest
) {}
