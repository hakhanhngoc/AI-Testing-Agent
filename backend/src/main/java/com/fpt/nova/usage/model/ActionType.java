package com.fpt.nova.usage.model;

/**
 * User-facing actions tracked in {@code user_actions}. Must match the
 * CHECK constraint on {@code user_actions.action_type} (Flyway V1 + V2).
 *
 * <p>Not every action triggers an LLM call — DISPATCH_TO_RUNNER for
 * example is a runner round-trip with zero token cost. Use
 * {@link #consumesLlmBudget()} to gate the per-user-per-day cost cap
 * check (P2-S3) so non-LLM actions don't get rejected when the cap is
 * already hit.
 */
public enum ActionType {
    SCENARIO_GENERATE,
    TESTCASE_GENERATE,
    PLAYWRIGHT_GENERATE,
    PIPELINE_RUN_FULL,
    FIX_SUGGESTION_RETRY,
    FIX_SUGGESTION_AUTO,
    DISPATCH_TO_RUNNER,
    SETTINGS_TEST;

    /** True if invoking this action will (typically) result in LLM token spend. */
    public boolean consumesLlmBudget() {
        return this != DISPATCH_TO_RUNNER;
    }
}
