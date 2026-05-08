package com.fpt.nova.execution.dto;

/**
 * Aggregate KPI block for the Results dashboard (US-5.1). Period is bounded
 * by the caller (default = last 7 days).
 */
public record DashboardSummary(
        long totalRuns,
        long passed,
        long failed,
        long errored,
        double passRate,
        Long avgDurationMs
) {}
