package com.fpt.nova.playwright.model;

/**
 * Lifecycle of a Playwright test JSON payload. Mirrors the CHECK constraint
 * on {@code playwright_tests.status} in V1__baseline.sql.
 *
 * <ul>
 *   <li>{@code GENERATED} — A3 just produced the JSON. Has not been validated
 *       against the v0.1 schema yet.</li>
 *   <li>{@code VALIDATED} — JSON parsed + structural check passed (required
 *       keys, non-empty tests[]). Safe to render in viewer/editor.</li>
 *   <li>{@code EXECUTABLE} — Runner accepted the payload at least once. From
 *       this state we can dispatch repeatedly without revalidating.</li>
 * </ul>
 */
public enum PlaywrightTestStatus {
    GENERATED,
    VALIDATED,
    EXECUTABLE
}
