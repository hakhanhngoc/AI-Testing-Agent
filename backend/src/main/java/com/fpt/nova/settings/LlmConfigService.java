package com.fpt.nova.settings;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fpt.nova.common.exception.ApiException;
import com.fpt.nova.settings.dto.LlmAgentConfig;
import com.fpt.nova.settings.dto.LlmAgentConfig.LlmProvider;
import com.fpt.nova.settings.dto.LlmConfig;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class LlmConfigService {

    public static final String SETTING_KEY = "llm.config";

    private static final Map<String, LlmAgentConfig> DEFAULT_AGENTS = buildDefaults();

    private final PlatformSettingRepository repository;
    private final ObjectMapper mapper;

    @Value("${ANTHROPIC_API_KEY:}")
    private String anthropicKey;

    @Value("${GOOGLE_VERTEX_PROJECT_ID:}")
    private String vertexProjectId;

    @Transactional(readOnly = true)
    public LlmConfig load() {
        Map<String, LlmAgentConfig> agents = repository.findByKey(SETTING_KEY)
                .map(this::parseStored)
                .orElse(DEFAULT_AGENTS);

        boolean mock = resolveMockMode(agents);
        return new LlmConfig(mock, agents, buildProviderStatus());
    }

    @Transactional
    public LlmConfig update(LlmConfig incoming, UUID updatedBy) {
        if (incoming.agents() == null || incoming.agents().isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "agents_required",
                    "agents map must contain at least one entry");
        }
        validateKeys(incoming.agents().keySet());

        String json;
        try {
            json = mapper.writeValueAsString(incoming.agents());
        } catch (JsonProcessingException e) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "serialization_failed",
                    "Failed to serialize LLM config");
        }

        var row = repository.findByKey(SETTING_KEY)
                .orElseGet(() -> PlatformSetting.builder()
                        .key(SETTING_KEY)
                        .description("Per-agent LLM provider configuration — see NOVA_EXECUTION_PLAN.md §2.6")
                        .build());
        row.setValue(json);
        row.setUpdatedBy(updatedBy);
        repository.save(row);

        return load();
    }

    public LlmAgentConfig agentConfig(String agent) {
        var loaded = load();
        var cfg = loaded.agents().get(agent);
        if (cfg == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "unknown_agent",
                    "No config for agent: " + agent);
        }
        return cfg;
    }

    // ------------------------------------------------------------------

    private Map<String, LlmAgentConfig> parseStored(PlatformSetting row) {
        try {
            return mapper.readValue(
                    row.getValue(),
                    mapper.getTypeFactory().constructMapType(
                            LinkedHashMap.class, String.class, LlmAgentConfig.class)
            );
        } catch (Exception e) {
            log.error("failed to parse stored llm.config — falling back to defaults", e);
            return DEFAULT_AGENTS;
        }
    }

    private boolean resolveMockMode(Map<String, LlmAgentConfig> agents) {
        // If EVERY agent is on MOCK provider, we report mockMode=true.
        // Otherwise false — real providers require real keys.
        return agents.values().stream().allMatch(a -> a.provider() == LlmProvider.MOCK);
    }

    private void validateKeys(java.util.Set<String> keys) {
        for (String k : keys) {
            if (!k.matches("A1|A2_scenario|A2_testcase|A3|A4")) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "unknown_agent",
                        "Invalid agent key: " + k);
            }
        }
    }

    private Map<String, LlmConfig.ProviderStatus> buildProviderStatus() {
        Map<String, LlmConfig.ProviderStatus> s = new LinkedHashMap<>();
        s.put("ANTHROPIC",     statusOf(anthropicKey,   "ANTHROPIC_API_KEY"));
        s.put("GOOGLE_VERTEX", statusOf(vertexProjectId, "GOOGLE_VERTEX_PROJECT_ID"));
        s.put("MOCK",          new LlmConfig.ProviderStatus(true, "Always available"));
        return s;
    }

    private static LlmConfig.ProviderStatus statusOf(String value, String envName) {
        return value == null || value.isBlank()
                ? new LlmConfig.ProviderStatus(false, envName + " is not set")
                : new LlmConfig.ProviderStatus(true, envName + " present");
    }

    private static Map<String, LlmAgentConfig> buildDefaults() {
        // Defaults align with NOVA_EXECUTION_PLAN.md §2.6 tiered strategy.
        // Mock-first so Sprint 1 dev works without real API keys.
        var m = new LinkedHashMap<String, LlmAgentConfig>();
        m.put("A1",          new LlmAgentConfig(LlmProvider.MOCK, "mock-a1",          0.2, 8000, 120));
        m.put("A2_scenario", new LlmAgentConfig(LlmProvider.MOCK, "mock-a2-scenario", 0.2, 8000, 120));
        m.put("A2_testcase", new LlmAgentConfig(LlmProvider.MOCK, "mock-a2-testcase", 0.2, 8000, 120));
        m.put("A3",          new LlmAgentConfig(LlmProvider.MOCK, "mock-a3",          0.2, 8000, 120));
        m.put("A4",          new LlmAgentConfig(LlmProvider.MOCK, "mock-a4",          0.2, 4000,  60));
        return m;
    }
}
