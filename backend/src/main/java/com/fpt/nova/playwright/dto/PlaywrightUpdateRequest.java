package com.fpt.nova.playwright.dto;

import com.fpt.nova.playwright.model.PlaywrightTestStatus;

import java.util.Map;

/**
 * Partial update for the editor (US-4.3). Currently only the JSON payload
 * is editable; status flips to VALIDATED on successful save.
 *
 * Null fields are left untouched.
 */
public record PlaywrightUpdateRequest(
        Map<String, Object> jsonContent,
        PlaywrightTestStatus status
) {}
