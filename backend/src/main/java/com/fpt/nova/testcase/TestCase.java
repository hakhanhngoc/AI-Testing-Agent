package com.fpt.nova.testcase;

import com.fpt.nova.scenario.TestScenario;
import com.fpt.nova.scenario.model.GeneratedBy;
import com.fpt.nova.testcase.model.TestCasePriority;
import com.fpt.nova.testcase.model.TestCaseStatus;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.UuidGenerator;

import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "test_cases")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TestCase {

    @Id
    @UuidGenerator
    @Column(name = "id", columnDefinition = "uuid")
    private UUID id;

    /**
     * Lazy-loaded parent. Eager fetch for list pages is forced via
     * {@code @EntityGraph} on the repository's findAll override so we avoid
     * N+1 without dragging the scenario in every single query.
     */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "scenario_id", nullable = false,
                foreignKey = @ForeignKey(name = "test_cases_scenario_id_fkey"))
    private TestScenario scenario;

    @Column(name = "title", nullable = false, length = 500)
    private String title;

    @Column(name = "precondition", columnDefinition = "text")
    private String precondition;

    @Enumerated(EnumType.STRING)
    @Column(name = "priority", nullable = false, length = 10)
    private TestCasePriority priority;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private TestCaseStatus status;

    @Enumerated(EnumType.STRING)
    @Column(name = "generated_by", nullable = false, length = 10)
    private GeneratedBy generatedBy;

    @Column(name = "version", nullable = false)
    private int version;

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
        if (status == null) status = TestCaseStatus.DRAFT;
        if (version == 0) version = 1;
        updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = OffsetDateTime.now();
    }
}
