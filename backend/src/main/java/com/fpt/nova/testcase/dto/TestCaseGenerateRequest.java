package com.fpt.nova.testcase.dto;

import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record TestCaseGenerateRequest(
        @NotNull UUID scenarioId
) {}
