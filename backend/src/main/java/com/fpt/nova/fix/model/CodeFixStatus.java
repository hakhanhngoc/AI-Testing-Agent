package com.fpt.nova.fix.model;

/**
 * Lifecycle of a code_fix_suggestions row. Mirrors the CHECK constraint
 * on {@code code_fix_suggestions.status} in V1__baseline.sql.
 *
 * <p>Per CLAUDE.md auto-commit invariant, NOVA never writes to the
 * source repo — ACCEPTED here means the developer manually applied the
 * patch (download or copy) and ticked the suggestion as resolved.
 */
public enum CodeFixStatus {
    SUGGESTED,
    ACCEPTED,
    REJECTED
}
