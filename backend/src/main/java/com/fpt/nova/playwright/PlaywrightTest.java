package com.fpt.nova.playwright;

import com.fpt.nova.playwright.model.PlaywrightTestStatus;
import com.fpt.nova.testcase.TestCase;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;

import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;

@Entity
@Table(name = "playwright_tests")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PlaywrightTest {

    @Id
    @UuidGenerator
    @Column(name = "id", columnDefinition = "uuid")
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "test_case_id", nullable = false,
                foreignKey = @ForeignKey(name = "playwright_tests_test_case_id_fkey"))
    private TestCase testCase;

    @Column(name = "schema_version", nullable = false, length = 10)
    private String schemaVersion;

    /**
     * Full Playwright JSON payload (schema v0.1). Stored as jsonb so the DB
     * can index/filter inside it later (e.g. find all payloads using a
     * specific selectorStrategy). At the Java layer we keep it untyped —
     * the contract belongs to docs/playwright-json-schema-v0.1.json, not
     * to a Java DTO.
     */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "json_content", nullable = false, columnDefinition = "jsonb")
    private Map<String, Object> jsonContent;

    /** Optional pre-rendered .spec.ts source. Populated by the runner converter. */
    @Column(name = "script_content", columnDefinition = "text")
    private String scriptContent;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private PlaywrightTestStatus status;

    @Column(name = "version", nullable = false)
    private int version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    @PrePersist
    void onCreate() {
        var now = OffsetDateTime.now();
        if (createdAt == null) createdAt = now;
        if (status == null) status = PlaywrightTestStatus.GENERATED;
        if (schemaVersion == null) schemaVersion = "0.1";
        if (version == 0) version = 1;
        updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = OffsetDateTime.now();
    }
}
