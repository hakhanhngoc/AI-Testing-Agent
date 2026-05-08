package com.fpt.nova.source.dto;

import java.util.Set;

public record UploadResponse(
        UploadedSourceInfo source,
        boolean sourceRootPathExists,
        int sourceFileCount,
        Set<String> detectedModules,
        int totalEntries
) {}
