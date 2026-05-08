package com.fpt.nova.execution.model;

/**
 * Status of a single test_results row. Mirrors the CHECK constraint
 * on {@code test_results.status} in V1__baseline.sql.
 */
public enum TestResultStatus {
    PASSED,
    FAILED,
    SKIPPED,
    ERROR
}
