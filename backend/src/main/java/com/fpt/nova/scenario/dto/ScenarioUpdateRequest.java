package com.fpt.nova.scenario.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fpt.nova.scenario.model.ScenarioPriority;
import com.fpt.nova.scenario.model.ScenarioStatus;
import com.fpt.nova.scenario.model.ScenarioType;
import jakarta.validation.constraints.Size;

/**
 * Partial update payload (US-1.3). Every field is nullable — the server
 * treats null as "don't touch" and applies only the non-null ones.
 *
 * Immutable fields (id, titleHash, generatedBy, version, parentScenarioId,
 * pipelineRunId, confidence, confidenceReason, prioritySignals, timestamps,
 * createdBy) are NOT accepted here. confidence is set exclusively by A2
 * per US-3.6 AC(6): "NOT recalculated when the user manually edits".
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ScenarioUpdateRequest(
        @Size(min = 1, max = 500) String title,
        @Size(max = 10_000) String description,
        @Size(max = 200) String module,
        ScenarioType type,
        ScenarioPriority priority,
        ScenarioStatus status,
        @Size(max = 500) String sourceFilePath,
        @Size(max = 200) String sourceFunction
) {}
