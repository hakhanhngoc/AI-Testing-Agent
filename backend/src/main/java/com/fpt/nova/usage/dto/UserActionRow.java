package com.fpt.nova.usage.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fpt.nova.usage.UserAction;
import com.fpt.nova.usage.model.ActionStatus;
import com.fpt.nova.usage.model.ActionType;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Row shape for the paginated action history table on /settings/usage. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record UserActionRow(
        UUID id,
        ActionType actionType,
        ActionStatus status,
        String entityType,
        UUID entityId,
        OffsetDateTime startedAt,
        OffsetDateTime finishedAt,
        Long durationMs,
        long tokensInput,
        long tokensOutput,
        BigDecimal costUsd,
        String errorMessage
) {
    public static UserActionRow from(UserAction ua) {
        return new UserActionRow(
                ua.getId(),
                ua.getActionType(),
                ua.getStatus(),
                ua.getEntityType(),
                ua.getEntityId(),
                ua.getStartedAt(),
                ua.getFinishedAt(),
                ua.getDurationMs(),
                ua.getTokensInput(),
                ua.getTokensOutput(),
                ua.getCostUsd(),
                ua.getErrorMessage()
        );
    }
}
