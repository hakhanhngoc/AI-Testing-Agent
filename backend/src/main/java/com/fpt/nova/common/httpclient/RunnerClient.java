package com.fpt.nova.common.httpclient;

import com.fpt.nova.common.config.NovaProperties;
import com.fpt.nova.common.exception.ApiException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Typed client for the Node.js Playwright runner (US-4.4 dispatch).
 *
 * The runner is synchronous for Sprint 3 — this client blocks until the
 * Playwright run finishes. The BE persists test_executions / test_results
 * rows from the response. Production async dispatch with Redis pub/sub
 * progress can replace this without changing the controller surface.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RunnerClient {

    private static final ParameterizedTypeReference<Map<String, Object>> MAP_TYPE =
            new ParameterizedTypeReference<>() {};

    private final NovaProperties props;
    private WebClient client;

    private WebClient webClient() {
        if (client == null) {
            client = WebClient.builder()
                    .baseUrl(props.getRunner().getBaseUrl())
                    .defaultHeader("Accept", MediaType.APPLICATION_JSON_VALUE)
                    .codecs(c -> c.defaultCodecs().maxInMemorySize(16 * 1024 * 1024))
                    .build();
        }
        return client;
    }

    /**
     * Execute the given Playwright JSON synchronously.
     * Returns {@code {executionId, status, durationMs, stdout, stderr,
     * validationFailed, validationIssues, artifacts: [...]}}.
     */
    public Map<String, Object> execute(UUID executionId,
                                       UUID userActionId,
                                       String mode,
                                       Map<String, Object> playwrightJson,
                                       Map<String, Object> runnerEnv) {
        Objects.requireNonNull(executionId, "executionId required");
        Objects.requireNonNull(userActionId, "userActionId required");
        Objects.requireNonNull(playwrightJson, "playwrightJson required");

        var body = new HashMap<String, Object>();
        body.put("executionId", executionId.toString());
        body.put("userActionId", userActionId.toString());
        body.put("mode", mode != null ? mode : "silent");
        body.put("payload", playwrightJson);
        if (runnerEnv != null && !runnerEnv.isEmpty()) {
            body.put("runnerEnv", runnerEnv);
        }

        try {
            Map<String, Object> raw = webClient().post()
                    .uri("/execute")
                    .bodyValue(body)
                    .retrieve()
                    .bodyToMono(MAP_TYPE)
                    .timeout(Duration.ofSeconds(props.getRunner().getTimeoutSeconds()))
                    .block();
            return raw == null ? Map.of() : raw;
        } catch (WebClientResponseException wcre) {
            log.warn("runner /execute returned {}: {}", wcre.getStatusCode(),
                    wcre.getResponseBodyAsString());
            throw new ApiException(HttpStatus.BAD_GATEWAY, "runner_failed",
                    "Runner rejected execute: " + wcre.getResponseBodyAsString());
        } catch (Exception e) {
            log.warn("runner /execute failed: {}", e.getMessage());
            throw new ApiException(HttpStatus.BAD_GATEWAY, "runner_unreachable",
                    "Runner service unreachable: " + e.getMessage());
        }
    }
}
