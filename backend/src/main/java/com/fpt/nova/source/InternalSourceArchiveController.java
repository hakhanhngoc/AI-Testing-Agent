package com.fpt.nova.source;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * P2-S2.2 — Internal endpoint that streams a previously-uploaded source
 * archive back to the Python ai-agents container so the Tree-sitter A1
 * pipeline can parse it without needing its own MinIO SDK + credentials.
 *
 * <p>Path is under {@code /api/internal/**} and therefore gated by
 * {@link com.fpt.nova.common.security.InternalSecretFilter} — only the
 * Python service with the shared X-Internal-Secret header can call it.
 *
 * <p>Streams the ZIP unmodified. The Python side opens it via
 * {@code zipfile.ZipFile} on a {@code BytesIO} so we never spill files
 * to disk on the BE side.
 */
@Slf4j
@RestController
@RequestMapping("/api/internal")
@RequiredArgsConstructor
public class InternalSourceArchiveController {

    private final SourceCodeService service;

    @GetMapping("/source-archive/{uploadId}")
    public ResponseEntity<InputStreamResource> archive(@PathVariable UUID uploadId) {
        var archive = service.openArchive(uploadId);
        var meta = archive.meta();
        log.debug("internal.archive_served uploadId={} size={} bytes", uploadId, archive.size());

        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("application/zip"))
                .contentLength(archive.size())
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + meta.getFilename() + "\"")
                .header("X-Source-Root-Path", meta.getSourceRootPath())
                .header("X-Source-File-Count", String.valueOf(meta.getFileCount()))
                .body(new InputStreamResource(archive.stream()));
    }
}
