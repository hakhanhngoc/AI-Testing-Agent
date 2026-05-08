package com.fpt.nova.source.dto;

import com.fpt.nova.source.SourceCodeUpload;

import java.time.OffsetDateTime;
import java.util.UUID;

public record UploadedSourceInfo(
        UUID id,
        String filename,
        long fileSizeBytes,
        Integer fileCount,
        String sourceRootPath,
        OffsetDateTime uploadedAt
) {
    public static UploadedSourceInfo from(SourceCodeUpload u) {
        return new UploadedSourceInfo(
                u.getId(),
                u.getFilename(),
                u.getFileSizeBytes(),
                u.getFileCount(),
                u.getSourceRootPath(),
                u.getUploadedAt()
        );
    }
}
