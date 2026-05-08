package com.fpt.nova.execution.model;

/**
 * Lifecycle of a single test_executions row. Mirrors the CHECK constraint
 * on {@code test_executions.status} in V1__baseline.sql.
 */
public enum ExecutionStatus {
    QUEUED,
    RUNNING,
    PASSED,
    FAILED,
    ERROR
}
