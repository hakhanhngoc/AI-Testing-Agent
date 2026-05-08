package com.fpt.nova.settings;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fpt.nova.common.exception.ApiException;
import com.fpt.nova.settings.dto.RunnerConfig;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class RunnerConfigService {

    public static final String SETTING_KEY = "runner.config";

    private final PlatformSettingRepository repository;
    private final ObjectMapper mapper;

    @Transactional(readOnly = true)
    public RunnerConfig load() {
        return repository.findByKey(SETTING_KEY)
                .map(this::parse)
                .orElseGet(RunnerConfig::defaults)
                .withDefaults();
    }

    @Transactional
    public RunnerConfig update(RunnerConfig incoming, UUID updatedBy) {
        String json;
        try {
            // Normalize empty webhook to null so persistence is consistent.
            // Env defaults left as null are filled at load time so a partial
            // patch from the UI never erases server-side defaults.
            var normalized = new RunnerConfig(
                    incoming.maxConcurrentRuns(),
                    incoming.outputDirectory().trim(),
                    (incoming.webhookUrl() == null || incoming.webhookUrl().isBlank())
                            ? null
                            : incoming.webhookUrl().trim(),
                    incoming.browser(),
                    incoming.headless(),
                    incoming.viewportWidth(),
                    incoming.viewportHeight(),
                    incoming.testTimeoutMs(),
                    incoming.actionTimeoutMs(),
                    incoming.captureScreenshots()
            );
            json = mapper.writeValueAsString(normalized);
        } catch (JsonProcessingException e) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "serialization_failed",
                    "Failed to serialize runner config");
        }

        var row = repository.findByKey(SETTING_KEY)
                .orElseGet(() -> PlatformSetting.builder()
                        .key(SETTING_KEY)
                        .description("Runner execution parameters (US-7.6)")
                        .build());
        row.setValue(json);
        row.setUpdatedBy(updatedBy);
        repository.save(row);

        return load();
    }

    private RunnerConfig parse(PlatformSetting row) {
        try {
            return mapper.readValue(row.getValue(), RunnerConfig.class);
        } catch (Exception e) {
            log.error("failed to parse stored runner.config — falling back to defaults", e);
            return RunnerConfig.defaults();
        }
    }
}
