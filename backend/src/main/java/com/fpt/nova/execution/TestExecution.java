package com.fpt.nova.execution;

import com.fpt.nova.execution.model.ExecutionStatus;
import com.fpt.nova.execution.model.RunMode;
import com.fpt.nova.playwright.PlaywrightTest;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.UuidGenerator;

import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "test_executions")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TestExecution {

    @Id
    @UuidGenerator
    @Column(name = "id", columnDefinition = "uuid")
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "playwright_test_id", nullable = false,
                foreignKey = @ForeignKey(name = "test_executions_playwright_test_id_fkey"))
    private PlaywrightTest playwrightTest;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private ExecutionStatus status;

    @Enumerated(EnumType.STRING)
    @Column(name = "run_mode", nullable = false, length = 10)
    private RunMode runMode;

    @Column(name = "browser_type", length = 20)
    private String browserType;

    @Column(name = "viewport_w")
    private Integer viewportW;

    @Column(name = "viewport_h")
    private Integer viewportH;

    @Column(name = "started_at")
    private OffsetDateTime startedAt;

    @Column(name = "completed_at")
    private OffsetDateTime completedAt;

    @Column(name = "duration_ms")
    private Long durationMs;

    @Column(name = "logs_url", length = 500)
    private String logsUrl;

    @Column(name = "trace_url", length = 500)
    private String traceUrl;

    @Column(name = "video_url", length = 500)
    private String videoUrl;

    @Column(name = "dispatched_by", columnDefinition = "uuid")
    private UUID dispatchedBy;

    @Column(name = "pipeline_run_id", columnDefinition = "uuid")
    private UUID pipelineRunId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @PrePersist
    void onCreate() {
        if (createdAt == null) createdAt = OffsetDateTime.now();
        if (status == null) status = ExecutionStatus.QUEUED;
        if (runMode == null) runMode = RunMode.silent;
    }
}
