package com.fpt.nova.execution;

import com.fpt.nova.execution.model.TestResultStatus;
import com.fpt.nova.testcase.TestCase;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.UuidGenerator;

import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "test_results")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TestResult {

    @Id
    @UuidGenerator
    @Column(name = "id", columnDefinition = "uuid")
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "execution_id", nullable = false,
                foreignKey = @ForeignKey(name = "test_results_execution_id_fkey"))
    private TestExecution execution;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "test_case_id", nullable = false,
                foreignKey = @ForeignKey(name = "test_results_test_case_id_fkey"))
    private TestCase testCase;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private TestResultStatus status;

    @Column(name = "failed_step_order")
    private Integer failedStepOrder;

    @Column(name = "error_message", columnDefinition = "text")
    private String errorMessage;

    @Column(name = "screenshot_url", length = 500)
    private String screenshotUrl;

    /** Per US-5.3 / US-5.4: human review of an automated failure. */
    @Column(name = "review_status", length = 20)
    private String reviewStatus;

    @Column(name = "reviewer_id", columnDefinition = "uuid")
    private UUID reviewerId;

    @Column(name = "review_comment", columnDefinition = "text")
    private String reviewComment;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @PrePersist
    void onCreate() {
        if (createdAt == null) createdAt = OffsetDateTime.now();
        if (reviewStatus == null) reviewStatus = "PENDING";
    }
}
