package com.fpt.nova.scenario.dto;

import com.fpt.nova.scenario.TestScenario;
import com.fpt.nova.scenario.model.*;

import java.time.OffsetDateTime;
import java.util.UUID;

/** Lightweight row view used by the Scenarios table (US-1.1). */
public record ScenarioSummary(
        UUID id,
        String title,
        String module,
        ScenarioType type,
        ScenarioPriority priority,
        PrioritySource prioritySource,
        ScenarioStatus status,
        ScenarioConfidence confidence,
        GeneratedBy generatedBy,
        String sourceFilePath,
        int version,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt
) {
    public static ScenarioSummary from(TestScenario s) {
        return new ScenarioSummary(
                s.getId(),
                s.getTitle(),
                s.getModule(),
                s.getType(),
                s.getPriority(),
                s.getPrioritySource(),
                s.getStatus(),
                s.getConfidence(),
                s.getGeneratedBy(),
                s.getSourceFilePath(),
                s.getVersion(),
                s.getCreatedAt(),
                s.getUpdatedAt()
        );
    }
}
