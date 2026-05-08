package com.fpt.nova.scenario;

import com.fpt.nova.scenario.model.*;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "test_scenarios")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TestScenario {

    @Id
    @UuidGenerator
    @Column(name = "id", columnDefinition = "uuid")
    private UUID id;

    @Column(name = "title", nullable = false, length = 500)
    private String title;

    @Column(name = "title_hash", nullable = false, length = 64, columnDefinition = "char(64)")
    private String titleHash;

    @Column(name = "description", columnDefinition = "text")
    private String description;

    @Column(name = "module", length = 200)
    private String module;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 30)
    private ScenarioType type;

    @Enumerated(EnumType.STRING)
    @Column(name = "priority", nullable = false, length = 10)
    private ScenarioPriority priority;

    @Enumerated(EnumType.STRING)
    @Column(name = "priority_source", nullable = false, length = 10)
    private PrioritySource prioritySource;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "priority_signals", columnDefinition = "jsonb")
    private List<String> prioritySignals;

    @Enumerated(EnumType.STRING)
    @Column(name = "confidence", length = 10)
    private ScenarioConfidence confidence;

    @Column(name = "confidence_reason", columnDefinition = "text")
    private String confidenceReason;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private ScenarioStatus status;

    @Column(name = "source_file_path", length = 500)
    private String sourceFilePath;

    @Column(name = "source_function", length = 200)
    private String sourceFunction;

    @Enumerated(EnumType.STRING)
    @Column(name = "generated_by", nullable = false, length = 10)
    private GeneratedBy generatedBy;

    @Column(name = "parent_scenario_id", columnDefinition = "uuid")
    private UUID parentScenarioId;

    @Column(name = "version", nullable = false)
    private int version;

    @Column(name = "pipeline_run_id", columnDefinition = "uuid")
    private UUID pipelineRunId;

    @Column(name = "created_by", nullable = false, columnDefinition = "uuid")
    private UUID createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    @PrePersist
    void onCreate() {
        var now = OffsetDateTime.now();
        if (createdAt == null) createdAt = now;
        if (status == null) status = ScenarioStatus.DRAFT;
        if (prioritySource == null) prioritySource = PrioritySource.AI;
        if (version == 0) version = 1;
        updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = OffsetDateTime.now();
    }
}
