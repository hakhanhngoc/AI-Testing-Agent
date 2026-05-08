package com.fpt.nova.testcase.dto;

import java.util.List;
import java.util.UUID;

public record TestCaseGenerateResponse(
        UUID userActionId,
        UUID scenarioId,
        int testCasesCreated,
        int droppedInvalid,
        List<TestCaseSummary> testCases
) {}
