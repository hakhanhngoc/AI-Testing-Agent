package com.fpt.nova.pipeline.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import java.util.UUID;

/**
 * Body for {@code POST /api/pipeline/run-full} (US-4.12).
 *
 * The pipeline begins from a source code upload (already on disk in MinIO)
 * and ends with a runner dispatch against the given target {@code baseUrl}.
 */
public record FullPipelineRequest(
        @NotNull UUID sourceUploadId,
        String targetModule,

        @Pattern(regexp = "^https?://.+",
                 message = "baseUrl must start with http:// or https://")
        String baseUrl
) {}
