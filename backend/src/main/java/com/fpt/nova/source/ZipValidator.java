package com.fpt.nova.source;

import com.fpt.nova.common.exception.ApiException;
import lombok.Builder;
import lombok.Value;
import org.springframework.http.HttpStatus;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashSet;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Streaming ZIP validator — no extraction to disk.
 *
 * Protects against:
 *   - path traversal      (entry names containing "../" or absolute paths)
 *   - zip bombs           (total uncompressed size, per-entry size, compression ratio)
 *   - deeply nested dirs  (depth cap)
 *
 * Also counts source files matching {.java, .ts, .tsx, .jsx, .js} under the
 * caller-supplied sourceRootPath so the UI can show "X files detected".
 */
public final class ZipValidator {

    private static final long MAX_UNCOMPRESSED_TOTAL = 500L * 1024 * 1024;   // 500 MB
    private static final long MAX_UNCOMPRESSED_PER_ENTRY = 100L * 1024 * 1024; // 100 MB
    private static final long MAX_COMPRESSION_RATIO = 200L;                  // 1:200
    private static final int  MAX_ENTRIES = 50_000;
    private static final int  MAX_PATH_DEPTH = 20;

    private static final Set<String> SOURCE_EXTENSIONS = Set.of(
            ".java", ".ts", ".tsx", ".jsx", ".js"
    );
    private static final Set<String> SKIP_DIRS = Set.of(
            "node_modules", "target", "build", "dist", ".git", ".idea", "__pycache__"
    );

    private ZipValidator() {}

    @Value
    @Builder
    public static class Result {
        int    totalEntries;
        long   totalUncompressed;
        boolean sourceRootPathExists;
        int    sourceFileCount;
        Set<String> detectedModules;   // top-level dirs beneath the root
    }

    public static Result validate(InputStream zipStream, String sourceRootPath) throws IOException {
        String normalizedRoot = normalizeRoot(sourceRootPath);

        int totalEntries = 0;
        long totalUncompressed = 0;
        boolean rootExists = false;
        int sourceFileCount = 0;
        Set<String> modules = new HashSet<>();

        try (var zis = new ZipInputStream(zipStream)) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                totalEntries++;
                if (totalEntries > MAX_ENTRIES) {
                    throw bad("zip_too_many_entries", "ZIP has more than " + MAX_ENTRIES + " entries");
                }

                String name = entry.getName();
                if (name.contains("..") || name.startsWith("/") || name.contains("\\")) {
                    throw bad("zip_path_traversal", "ZIP entry contains unsafe path: " + name);
                }
                if (name.chars().filter(c -> c == '/').count() > MAX_PATH_DEPTH) {
                    throw bad("zip_depth_exceeded", "Path too deep: " + name);
                }

                long size = entry.getSize();           // may be -1 if unknown
                long compressed = entry.getCompressedSize();

                if (size > MAX_UNCOMPRESSED_PER_ENTRY) {
                    throw bad("zip_entry_too_large", "Entry exceeds 100 MB: " + name);
                }
                if (size > 0 && compressed > 0 && size / compressed > MAX_COMPRESSION_RATIO) {
                    throw bad("zip_compression_ratio",
                            "Suspicious compression ratio for entry: " + name);
                }

                // For entries with unknown size or high ratio, drain via streaming counter
                long actual = 0;
                byte[] buf = new byte[8 * 1024];
                int n;
                while ((n = zis.read(buf)) > 0) {
                    actual += n;
                    if (actual > MAX_UNCOMPRESSED_PER_ENTRY) {
                        throw bad("zip_entry_too_large",
                                "Entry exceeds 100 MB (streamed): " + name);
                    }
                    totalUncompressed += n;
                    if (totalUncompressed > MAX_UNCOMPRESSED_TOTAL) {
                        throw bad("zip_total_too_large",
                                "Total uncompressed size exceeds 500 MB");
                    }
                }

                if (entry.isDirectory()) continue;
                if (shouldSkip(name)) continue;

                // Check membership under the source root
                if (name.startsWith(normalizedRoot)) {
                    rootExists = true;
                    String rel = name.substring(normalizedRoot.length());
                    if (isSourceFile(rel)) {
                        sourceFileCount++;
                        int slash = rel.indexOf('/');
                        if (slash > 0) modules.add(rel.substring(0, slash));
                    }
                }
            }
        }

        return Result.builder()
                .totalEntries(totalEntries)
                .totalUncompressed(totalUncompressed)
                .sourceRootPathExists(rootExists)
                .sourceFileCount(sourceFileCount)
                .detectedModules(modules)
                .build();
    }

    private static String normalizeRoot(String raw) {
        if (raw == null || raw.isBlank()) return "";
        String s = raw.trim().replace('\\', '/');
        while (s.startsWith("/")) s = s.substring(1);
        if (!s.isEmpty() && !s.endsWith("/")) s = s + "/";
        return s;
    }

    private static boolean shouldSkip(String name) {
        for (String d : SKIP_DIRS) {
            if (name.contains("/" + d + "/") || name.startsWith(d + "/")) return true;
        }
        return name.endsWith(".test.ts") || name.endsWith(".spec.ts")
                || name.endsWith(".test.tsx") || name.endsWith(".spec.tsx");
    }

    private static boolean isSourceFile(String rel) {
        int dot = rel.lastIndexOf('.');
        if (dot < 0) return false;
        return SOURCE_EXTENSIONS.contains(rel.substring(dot).toLowerCase());
    }

    private static ApiException bad(String code, String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, code, message);
    }
}
