package com.fpt.nova.testcase.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fpt.nova.testcase.model.TestCasePriority;
import com.fpt.nova.testcase.model.TestCaseStatus;
import jakarta.validation.constraints.Size;

/**
 * Partial update payload (US-2.4). Null fields are left untouched.
 *
 * Immutable from this endpoint: id, scenario, generatedBy, version, createdBy,
 * createdAt. Step list is owned separately (US-2.5 SHOULD-HAVE inline editor).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record TestCaseUpdateRequest(
        @Size(min = 1, max = 500) String title,
        @Size(max = 5_000) String precondition,
        TestCasePriority priority,
        TestCaseStatus status
) {}
