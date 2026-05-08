package com.fpt.nova.scenario.dto;

import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record ScenarioGenerateRequest(
        @NotNull UUID sourceUploadId,
        String targetModule
) {}
