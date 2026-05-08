package com.fpt.nova.usage.dto;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Payload posted by the Python ai-agents service to
 * POST /api/internal/llm-audit after each provider.invoke().
 * See ai-agents/src/nova_agents/audit.py.
 */
public record LlmAuditIngestRequest(
        @NotNull UUID userActionId,
        UUID pipelineRunId,
        @Size(max = 30)  String stageName,
        @Size(max = 30)  String agentName,
        @Size(max = 30)  String provider,
        @Size(max = 100) String model,
        @Size(max = 20)  String promptVersion,
        @Min(0) long inputTokens,
        @Min(0) long outputTokens,
        Long cachedTokens,
        boolean cachedHit,
        @DecimalMin("0.0") BigDecimal costUsd,
        @Min(0) Long durationMs,
        @Size(max = 50) String errorCode,
        // P2-S6 A2: optional plaintext sample (~2k chars). Encrypted at rest by
        // LlmAuditEncryption before persisting; never logged in cleartext.
        @Size(max = 2000) String userPromptSample
) {}
