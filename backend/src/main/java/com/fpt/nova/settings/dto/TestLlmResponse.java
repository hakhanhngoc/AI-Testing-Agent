package com.fpt.nova.settings.dto;

public record TestLlmResponse(
        boolean success,
        String agent,
        String provider,
        String model,
        Integer inputTokens,
        Integer outputTokens,
        Long durationMs,
        String errorCode,
        String errorMessage
) {}
