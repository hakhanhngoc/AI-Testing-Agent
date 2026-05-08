package com.fpt.nova.fix.model;

/**
 * Coarse classification of a Playwright test failure. Mirrors the CHECK
 * constraint on {@code code_fix_suggestions.failure_category} in
 * V1__baseline.sql. A4 picks the category from the failure context and
 * the FE uses it to route the fix UI (assertion vs selector vs runtime).
 */
public enum FailureCategory {
    ASSERTION,
    RUNTIME,
    TIMEOUT,
    SELECTOR_NOT_FOUND,
    OTHER
}
