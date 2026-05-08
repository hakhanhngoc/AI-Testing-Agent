package com.fpt.nova.fix;

import com.fpt.nova.execution.TestResult;
import com.fpt.nova.fix.model.CodeFixStatus;
import com.fpt.nova.fix.model.FailureCategory;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.UuidGenerator;

import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "code_fix_suggestions")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CodeFixSuggestion {

    @Id
    @UuidGenerator
    @Column(name = "id", columnDefinition = "uuid")
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "test_result_id", nullable = false,
                foreignKey = @ForeignKey(name = "code_fix_suggestions_test_result_id_fkey"))
    private TestResult testResult;

    @Column(name = "source_file_path", nullable = false, length = 500)
    private String sourceFilePath;

    @Column(name = "line_range_start")
    private Integer lineRangeStart;

    @Column(name = "line_range_end")
    private Integer lineRangeEnd;

    @Enumerated(EnumType.STRING)
    @Column(name = "failure_category", length = 30)
    private FailureCategory failureCategory;

    @Column(name = "original_code", nullable = false, columnDefinition = "text")
    private String originalCode;

    @Column(name = "suggested_code", nullable = false, columnDefinition = "text")
    private String suggestedCode;

    @Column(name = "explanation", columnDefinition = "text")
    private String explanation;

    /** Unified diff (US-6.2 download patch). */
    @Column(name = "patch_content", columnDefinition = "text")
    private String patchContent;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private CodeFixStatus status;

    @Column(name = "rejected_reason", columnDefinition = "text")
    private String rejectedReason;

    @Column(name = "decided_by", columnDefinition = "uuid")
    private UUID decidedBy;

    @Column(name = "decided_at")
    private OffsetDateTime decidedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @PrePersist
    void onCreate() {
        if (createdAt == null) createdAt = OffsetDateTime.now();
        if (status == null) status = CodeFixStatus.SUGGESTED;
    }
}
