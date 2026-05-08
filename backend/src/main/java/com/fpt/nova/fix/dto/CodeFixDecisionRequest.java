package com.fpt.nova.fix.dto;

import com.fpt.nova.fix.model.CodeFixStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Body for {@code PATCH /api/fixes/{id}}. The developer marks a suggestion
 * ACCEPTED (after manually applying it) or REJECTED with a reason.
 */
public record CodeFixDecisionRequest(
        @NotNull CodeFixStatus status,

        @Size(max = 1_000)
        String rejectedReason
) {}
