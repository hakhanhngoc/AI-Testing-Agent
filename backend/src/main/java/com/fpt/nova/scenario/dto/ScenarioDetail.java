package com.fpt.nova.scenario.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fpt.nova.scenario.TestScenario;
import com.fpt.nova.scenario.model.*;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** Full scenario payload returned by GET /api/scenarios/{id} (US-1.6). */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ScenarioDetail(
        UUID id,
        String title,
        String description,
        String module,
        ScenarioType type,
        ScenarioPriority priority,
        PrioritySource prioritySource,
        List<String> prioritySignals,
        ScenarioStatus status,
        ScenarioConfidence confidence,
        String confidenceReason,
        String sourceFilePath,
        String sourceFunction,
        GeneratedBy generatedBy,
        UUID parentScenarioId,
        int version,
        UUID pipelineRunId,
        UUID createdBy,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt
) {
    public static ScenarioDetail from(TestScenario s) {
        return new ScenarioDetail(
                s.getId(),
                s.getTitle(),
                s.getDescription(),
                s.getModule(),
                s.getType(),
                s.getPriority(),
                s.getPrioritySource(),
                s.getPrioritySignals(),
                s.getStatus(),
                s.getConfidence(),
                s.getConfidenceReason(),
                s.getSourceFilePath(),
                s.getSourceFunction(),
                s.getGeneratedBy(),
                s.getParentScenarioId(),
                s.getVersion(),
                s.getPipelineRunId(),
                s.getCreatedBy(),
                s.getCreatedAt(),
                s.getUpdatedAt()
        );
    }
}
