package com.fpt.nova.usage;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.UuidGenerator;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "llm_audit")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class LlmAudit {

    @Id
    @UuidGenerator
    @Column(name = "id", columnDefinition = "uuid")
    private UUID id;

    @Column(name = "user_action_id", nullable = false, columnDefinition = "uuid")
    private UUID userActionId;

    @Column(name = "pipeline_run_id", columnDefinition = "uuid")
    private UUID pipelineRunId;

    @Column(name = "stage_name", length = 30)
    private String stageName;

    @Column(name = "agent_name", length = 30)
    private String agentName;

    @Column(name = "provider", length = 30)
    private String provider;

    @Column(name = "model", length = 100)
    private String model;

    @Column(name = "prompt_version", length = 20)
    private String promptVersion;

    @Column(name = "input_tokens", nullable = false)
    private long inputTokens;

    @Column(name = "output_tokens", nullable = false)
    private long outputTokens;

    @Column(name = "cached_hit", nullable = false)
    private boolean cachedHit;

    @Column(name = "cached_tokens")
    private Long cachedTokens;

    @Column(name = "cost_usd", nullable = false, precision = 10, scale = 6)
    private BigDecimal costUsd;

    @Column(name = "duration_ms")
    private Long durationMs;

    @Column(name = "error_code", length = 50)
    private String errorCode;

    /**
     * Encrypted user-prompt sample (V5 / P2-S6 A2). Stored as
     * {@code "v1:" + base64(iv || ct || tag)}; always written through
     * {@link LlmAuditEncryption#encrypt(String)} and read through
     * {@link LlmAuditEncryption#decrypt(String)}. Never expose the raw
     * column value — decrypt before returning to UI / API.
     */
    @Column(name = "user_prompt_sample", columnDefinition = "text")
    private String userPromptSample;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @PrePersist
    void onCreate() {
        if (createdAt == null) createdAt = OffsetDateTime.now();
        if (costUsd == null)   costUsd   = BigDecimal.ZERO;
    }
}
