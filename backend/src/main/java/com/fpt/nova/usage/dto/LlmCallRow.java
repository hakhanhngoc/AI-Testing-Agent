package com.fpt.nova.usage.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fpt.nova.usage.LlmAudit;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Drill-down row under a user action. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record LlmCallRow(
        UUID id,
        String stageName,
        String agentName,
        String provider,
        String model,
        long inputTokens,
        long outputTokens,
        boolean cachedHit,
        BigDecimal costUsd,
        Long durationMs,
        String errorCode,
        // Decrypted by LlmAuditEncryption.decrypt — null when no sample was
        // captured or decryption failed (degrades open, never blocks the page).
        String userPromptSample,
        OffsetDateTime createdAt
) {
    public static LlmCallRow from(LlmAudit a, String decryptedPromptSample) {
        return new LlmCallRow(
                a.getId(),
                a.getStageName(),
                a.getAgentName(),
                a.getProvider(),
                a.getModel(),
                a.getInputTokens(),
                a.getOutputTokens(),
                a.isCachedHit(),
                a.getCostUsd(),
                a.getDurationMs(),
                a.getErrorCode(),
                decryptedPromptSample,
                a.getCreatedAt()
        );
    }
}
