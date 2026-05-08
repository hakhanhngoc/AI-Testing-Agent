package com.fpt.nova.usage.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fpt.nova.usage.model.ActionType;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Response of GET /api/usage/me/summary — see docs/token-tracking.md. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record UsageSummary(
        Period period,
        Totals totals,
        List<ActionBreakdown> breakdownByAction
) {
    public record Period(LocalDate from, LocalDate to) {}

    public record Totals(
            long actions,
            long tokensInput,
            long tokensOutput,
            long tokensCached,
            BigDecimal costUsd,
            BigDecimal costSavedUsd
    ) {}

    public record ActionBreakdown(
            ActionType actionType,
            long count,
            long tokensInput,
            long tokensOutput,
            BigDecimal costUsd
    ) {}
}
