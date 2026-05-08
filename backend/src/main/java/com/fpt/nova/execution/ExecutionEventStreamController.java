package com.fpt.nova.execution;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fpt.nova.execution.dto.ExecutionDetail;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.connection.ReactiveSubscription;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;

/**
 * Phase 2 Sprint 4: SSE bridge from runner Redis pub/sub to the FE.
 *
 * <p>The runner publishes lifecycle events (started, validation_failed,
 * playwright_finished, finished) on {@code runs:{executionId}}. This
 * controller subscribes via {@link ReactiveStringRedisTemplate} and
 * forwards each message as a Server-Sent Event so the FE can drop the
 * 2-second polling loop when SSE is healthy. Polling stays as a
 * fallback path for clients that can't open EventSource (corporate
 * proxies, mobile background tabs).
 *
 * <p>Connection lifecycle:
 * <ul>
 *   <li>Initial event {@code snapshot} carries the current
 *       {@link ExecutionDetail} so the client doesn't race the first
 *       Redis message.</li>
 *   <li>Each Redis message → one SSE event with that event's
 *       {@code type} as the SSE event name.</li>
 *   <li>A heartbeat fires every 25s to keep proxies / load balancers
 *       from idling the connection.</li>
 *   <li>Connection completes after a {@code finished} or
 *       {@code validation_failed} event so the FE knows when to stop
 *       listening — the client may still keep the EventSource open
 *       and the FE's onerror handler will reconnect; that's fine.</li>
 *   <li>Hard timeout at 30 minutes regardless — for dispatchers that
 *       run a too-long suite.</li>
 * </ul>
 */
@Slf4j
@RestController
@RequiredArgsConstructor
public class ExecutionEventStreamController {

    private static final Duration HEARTBEAT = Duration.ofSeconds(25);
    private static final Duration HARD_TIMEOUT = Duration.ofMinutes(30);

    private final ReactiveStringRedisTemplate reactiveRedis;
    private final ExecutionService executionService;
    private final ObjectMapper mapper;

    @GetMapping(
            value = "/api/executions/{id}/events",
            produces = MediaType.TEXT_EVENT_STREAM_VALUE
    )
    public Flux<ServerSentEvent<Object>> stream(@PathVariable("id") UUID executionId) {
        // 1. Snapshot from the DB — guarantees the FE always has a
        //    starting state regardless of how late it connects.
        ExecutionDetail snapshot = executionService.findById(executionId);
        ServerSentEvent<Object> snapshotEvent = ServerSentEvent.<Object>builder(snapshot)
                .event("snapshot")
                .id(executionId.toString())
                .build();

        // 2. Live tail from Redis. listenToChannel returns a Flux that
        //    completes only when the underlying connection closes; we
        //    cap it with takeUntil(finished/validation_failed) so the
        //    FE knows it can stop listening.
        Flux<ServerSentEvent<Object>> live = reactiveRedis
                .listenToChannel("runs:" + executionId)
                .map(ReactiveSubscription.Message::getMessage)
                .map(this::parseRedisPayload)
                .map(payload -> {
                    String type = (payload.get("type") instanceof String s) ? s : "event";
                    return ServerSentEvent.<Object>builder(payload)
                            .event(type)
                            .id(executionId.toString())
                            .build();
                })
                .takeUntil(this::isTerminalEvent)
                .timeout(HARD_TIMEOUT, terminalTimeoutEvent());

        // 3. Heartbeat — periodic comment-event so idling proxies don't
        //    drop the connection. Comments don't trigger the FE's
        //    `message` handler so they're invisible to app code.
        Flux<ServerSentEvent<Object>> heartbeat = Flux.interval(HEARTBEAT)
                .map(i -> ServerSentEvent.<Object>builder().comment("hb").build());

        return Flux.concat(Flux.just(snapshotEvent), Flux.merge(live, heartbeat));
    }

    /** Decode a Redis payload to a Map; on parse failure return the raw text wrapped. */
    @SuppressWarnings("unchecked")
    private Map<String, Object> parseRedisPayload(String json) {
        try {
            return mapper.readValue(json, Map.class);
        } catch (Exception e) {
            log.warn("sse.bad_redis_payload error={} raw={}", e.getMessage(),
                    json.length() > 200 ? json.substring(0, 200) + "…" : json);
            return Map.of("type", "raw", "data", json);
        }
    }

    private boolean isTerminalEvent(ServerSentEvent<Object> ev) {
        Object data = ev.data();
        if (data instanceof Map<?, ?> map) {
            Object type = map.get("type");
            return "finished".equals(type) || "validation_failed".equals(type);
        }
        return false;
    }

    /** Synthetic SSE we emit when the hard 30min timer trips. */
    private Flux<ServerSentEvent<Object>> terminalTimeoutEvent() {
        return Flux.just(ServerSentEvent.<Object>builder(
                Map.<String, Object>of(
                        "type", "stream_timeout",
                        "message", "SSE connection idle past 30 minutes — reconnect to resume"
                ))
                .event("stream_timeout")
                .build());
    }
}
