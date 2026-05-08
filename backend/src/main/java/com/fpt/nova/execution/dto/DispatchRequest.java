package com.fpt.nova.execution.dto;

import com.fpt.nova.execution.model.RunMode;

import java.util.UUID;

/**
 * Body for {@code POST /api/playwright/{id}/dispatch} (US-4.4).
 *
 * Most fields are optional — when null, the runner config defaults are used.
 */
public record DispatchRequest(
        UUID playwrightTestId,
        RunMode mode,
        String browser,
        Boolean headless,
        Integer viewportWidth,
        Integer viewportHeight
) {}
