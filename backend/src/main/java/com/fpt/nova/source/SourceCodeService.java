package com.fpt.nova.source;

import com.fpt.nova.common.config.NovaProperties;
import com.fpt.nova.common.exception.ApiException;
import com.fpt.nova.source.dto.UploadResponse;
import com.fpt.nova.source.dto.UploadedSourceInfo;
import io.minio.GetObjectArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.StatObjectArgs;
import io.minio.StatObjectResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.util.Optional;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class SourceCodeService {

    private static final long MAX_UPLOAD_BYTES = 100L * 1024 * 1024; // 100 MB per AC(1)

    private final SourceCodeUploadRepository repository;
    private final MinioClient minioClient;
    private final NovaProperties props;

    public Optional<UploadedSourceInfo> currentUpload() {
        return repository.findTopByOrderByUploadedAtDesc().map(UploadedSourceInfo::from);
    }

    /**
     * Bundle of metadata + a fresh InputStream over the stored ZIP. Caller
     * is responsible for closing the stream. Used by the internal
     * {@code /api/internal/source-archive/{id}} endpoint that lets the
     * Python tree-sitter A1 reach into MinIO without a separate SDK.
     */
    public record SourceArchive(SourceCodeUpload meta, InputStream stream, long size) {}

    @Transactional(readOnly = true)
    public SourceArchive openArchive(UUID uploadId) {
        var meta = repository.findById(uploadId).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "source_upload_not_found",
                        "Source upload not found: " + uploadId));
        try {
            // Stat first so the Content-Length header is accurate. Avoids
            // chunked transfer for the Python httpx client which prefers
            // a fixed length when streaming through zipfile.
            StatObjectResponse stat = minioClient.statObject(StatObjectArgs.builder()
                    .bucket(props.getMinio().getBucketUploads())
                    .object(meta.getObjectStorageKey())
                    .build());
            InputStream in = minioClient.getObject(GetObjectArgs.builder()
                    .bucket(props.getMinio().getBucketUploads())
                    .object(meta.getObjectStorageKey())
                    .build());
            return new SourceArchive(meta, in, stat.size());
        } catch (Exception e) {
            log.error("MinIO getObject failed for {}", uploadId, e);
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "storage_failed",
                    "Failed to read uploaded archive");
        }
    }

    /**
     * Upload + validate.
     * <ol>
     *   <li>Validate multipart: .zip, within 100 MB</li>
     *   <li>Stream through {@link ZipValidator} (zip-bomb safe, no disk extract)</li>
     *   <li>Put raw ZIP into MinIO bucket nova-uploads</li>
     *   <li>Persist record (doesn't delete prior records — history retained)</li>
     * </ol>
     */
    @Transactional
    public UploadResponse upload(MultipartFile file, String sourceRootPath, UUID userId) {
        validateMultipart(file);
        if (sourceRootPath == null || sourceRootPath.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "source_root_required",
                    "sourceRootPath is required (e.g. src/main/java)");
        }

        ZipValidator.Result result;
        try (var in = file.getInputStream()) {
            result = ZipValidator.validate(in, sourceRootPath);
        } catch (ApiException e) {
            throw e;
        } catch (IOException e) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "zip_corrupt",
                    "ZIP file is corrupt or unreadable: " + e.getMessage());
        }

        // Upload the raw ZIP to MinIO so ai-agents can re-extract on demand
        UUID uploadId = UUID.randomUUID();
        String objectKey = "source/" + uploadId + ".zip";
        try (var in = file.getInputStream()) {
            minioClient.putObject(PutObjectArgs.builder()
                    .bucket(props.getMinio().getBucketUploads())
                    .object(objectKey)
                    .stream(in, file.getSize(), -1)
                    .contentType("application/zip")
                    .build());
        } catch (Exception e) {
            log.error("MinIO putObject failed", e);
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "storage_failed",
                    "Failed to store uploaded file");
        }

        var record = SourceCodeUpload.builder()
                .id(uploadId)
                .filename(safeFilename(file.getOriginalFilename()))
                .fileSizeBytes(file.getSize())
                .fileCount(result.getSourceFileCount())
                .sourceRootPath(sourceRootPath.trim())
                .extractedPath("minio://" + props.getMinio().getBucketUploads() + "/" + objectKey)
                .objectStorageKey(objectKey)
                .uploadedBy(userId)
                .build();
        repository.save(record);

        return new UploadResponse(
                UploadedSourceInfo.from(record),
                result.isSourceRootPathExists(),
                result.getSourceFileCount(),
                result.getDetectedModules(),
                result.getTotalEntries()
        );
    }

    private void validateMultipart(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "file_required", "File is required");
        }
        if (file.getSize() > MAX_UPLOAD_BYTES) {
            throw new ApiException(HttpStatus.PAYLOAD_TOO_LARGE, "file_too_large",
                    "ZIP exceeds the 100 MB limit");
        }
        String name = file.getOriginalFilename();
        if (name == null || !name.toLowerCase().endsWith(".zip")) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "unsupported_format",
                    "Only .zip files are accepted");
        }
    }

    private static String safeFilename(String raw) {
        if (raw == null) return "source.zip";
        // drop any path components a browser/client may have included
        String base = raw.replace('\\', '/');
        int slash = base.lastIndexOf('/');
        String stripped = slash >= 0 ? base.substring(slash + 1) : base;
        return stripped.replaceAll("[^A-Za-z0-9._-]", "_");
    }
}
