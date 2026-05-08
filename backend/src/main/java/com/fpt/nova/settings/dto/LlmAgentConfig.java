package com.fpt.nova.settings.dto;

import jakarta.validation.constraints.*;

public record LlmAgentConfig(
        @NotNull LlmProvider provider,
        @NotBlank String model,
        @DecimalMin("0.0") @DecimalMax("2.0") double temperature,
        @Min(100) @Max(64_000) int maxOutputTokens,
        @Min(10) @Max(600) int timeoutSeconds
) {
    public enum LlmProvider {
        ANTHROPIC,
        GOOGLE_VERTEX,
        MOCK
    }
}
