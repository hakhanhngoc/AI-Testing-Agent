package com.fpt.nova.usage;

import com.fpt.nova.usage.model.ActionStatus;
import com.fpt.nova.usage.model.ActionType;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.UuidGenerator;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "user_actions")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class UserAction {

    @Id
    @UuidGenerator
    @Column(name = "id", columnDefinition = "uuid")
    private UUID id;

    @Column(name = "user_id", nullable = false, columnDefinition = "uuid")
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "action_type", nullable = false, length = 50)
    private ActionType actionType;

    @Column(name = "entity_type", length = 50)
    private String entityType;

    @Column(name = "entity_id", columnDefinition = "uuid")
    private UUID entityId;

    @Column(name = "pipeline_run_id", columnDefinition = "uuid")
    private UUID pipelineRunId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private ActionStatus status;

    @Column(name = "started_at", nullable = false)
    private OffsetDateTime startedAt;

    @Column(name = "finished_at")
    private OffsetDateTime finishedAt;

    @Column(name = "duration_ms")
    private Long durationMs;

    @Column(name = "tokens_input", nullable = false)
    private long tokensInput;

    @Column(name = "tokens_output", nullable = false)
    private long tokensOutput;

    @Column(name = "tokens_cached", nullable = false)
    private long tokensCached;

    @Column(name = "cost_usd", nullable = false, precision = 10, scale = 6)
    private BigDecimal costUsd;

    @Column(name = "cost_saved_usd", nullable = false, precision = 10, scale = 6)
    private BigDecimal costSavedUsd;

    @Column(name = "error_message", columnDefinition = "text")
    private String errorMessage;

    @Column(name = "client_ip", columnDefinition = "inet")
    private String clientIp;

    @Column(name = "user_agent", columnDefinition = "text")
    private String userAgent;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @PrePersist
    void onCreate() {
        var now = OffsetDateTime.now();
        if (createdAt == null) createdAt = now;
        if (startedAt == null) startedAt = now;
        if (status == null) status = ActionStatus.RUNNING;
        if (costUsd == null) costUsd = BigDecimal.ZERO;
        if (costSavedUsd == null) costSavedUsd = BigDecimal.ZERO;
    }
}
