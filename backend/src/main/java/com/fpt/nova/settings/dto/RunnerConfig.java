package com.fpt.nova.settings.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.*;

/**
 * Runner-level execution parameters (US-7.6 + US-4.10). Stored under
 * {@code platform_settings.key = 'runner.config'}.
 *
 * Fields split into:
 * <ul>
 *   <li>Operational (US-7.6): {@code maxConcurrentRuns}, {@code outputDirectory},
 *       {@code webhookUrl}.</li>
 *   <li>Per-test environment defaults (US-4.10): {@code browser},
 *       {@code headless}, viewport, timeouts. These are passed to the
 *       runner as the default {@code runnerEnv} body for every dispatch
 *       and can be overridden per-execution from the UI later.</li>
 * </ul>
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record RunnerConfig(
        @Min(1) @Max(10)
        int maxConcurrentRuns,

        @NotBlank
        @Size(max = 500)
        String outputDirectory,

        @Pattern(regexp = "^$|^https://.*", message = "Webhook URL must start with https:// if provided")
        @Size(max = 500)
        String webhookUrl,

        @Pattern(regexp = "^(chromium|firefox|webkit)$",
                 message = "browser must be chromium, firefox, or webkit")
        String browser,

        Boolean headless,

        @Min(320) @Max(7680)
        Integer viewportWidth,

        @Min(240) @Max(4320)
        Integer viewportHeight,

        @Min(1_000) @Max(600_000)
        Integer testTimeoutMs,

        @Min(100) @Max(120_000)
        Integer actionTimeoutMs,

        Boolean captureScreenshots
) {
    public static RunnerConfig defaults() {
        return new RunnerConfig(
                1,
                "/var/lib/nova/runner",
                null,
                "chromium",
                true,
                1280,
                720,
                60_000,
                15_000,
                true
        );
    }

    /** Apply defaults to any null env field so callers always see a complete config. */
    public RunnerConfig withDefaults() {
        var d = defaults();
        return new RunnerConfig(
                maxConcurrentRuns,
                outputDirectory,
                webhookUrl,
                browser != null ? browser : d.browser(),
                headless != null ? headless : d.headless(),
                viewportWidth != null ? viewportWidth : d.viewportWidth(),
                viewportHeight != null ? viewportHeight : d.viewportHeight(),
                testTimeoutMs != null ? testTimeoutMs : d.testTimeoutMs(),
                actionTimeoutMs != null ? actionTimeoutMs : d.actionTimeoutMs(),
                captureScreenshots != null ? captureScreenshots : d.captureScreenshots()
        );
    }
}
