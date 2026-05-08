package com.fpt.nova.settings.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.Map;

/**
 * Stored under platform_settings.key = 'llm.config'.
 *
 * Provider credentials (API keys) are NOT part of this payload — they live
 * in environment variables (ANTHROPIC_API_KEY, GOOGLE_VERTEX_*) so they
 * never round-trip through the web layer. The UI surfaces credential
 * readiness via {@link #providerStatus}, which is computed server-side.
 */
public record LlmConfig(
        boolean mockMode,
        @NotNull @NotEmpty
        @Valid
        Map<String, LlmAgentConfig> agents,      // keys: A1 / A2_scenario / A2_testcase / A3 / A4
        Map<String, ProviderStatus> providerStatus  // computed; ignored on PATCH
) {

    /** Returned only on GET — the UI shows ✓/✗ next to each provider. */
    public record ProviderStatus(boolean configured, String detail) {}
}
