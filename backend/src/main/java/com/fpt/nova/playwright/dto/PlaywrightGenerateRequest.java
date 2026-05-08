package com.fpt.nova.playwright.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import java.util.UUID;

/**
 * Body for {@code POST /api/playwright/generate} (US-4.1). Triggers A3 to
 * produce a Playwright JSON for the given test case.
 */
public record PlaywrightGenerateRequest(
        @NotNull UUID testCaseId,

        @NotBlank
        @Pattern(regexp = "^https?://.+", message = "baseUrl must start with http:// or https://")
        String baseUrl
) {}
