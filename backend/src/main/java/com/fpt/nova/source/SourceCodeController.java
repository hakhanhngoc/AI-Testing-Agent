package com.fpt.nova.source;

import com.fpt.nova.common.exception.ApiException;
import com.fpt.nova.common.security.UserPrincipal;
import com.fpt.nova.source.dto.UploadResponse;
import com.fpt.nova.source.dto.UploadedSourceInfo;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/source")
@RequiredArgsConstructor
public class SourceCodeController {

    private final SourceCodeService service;

    @GetMapping("/current")
    public ResponseEntity<UploadedSourceInfo> current() {
        return service.currentUpload()
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAnyRole('QA_LEAD', 'ADMIN')")
    public UploadResponse upload(
            @RequestPart("file") MultipartFile file,
            @RequestPart("sourceRootPath") @NotBlank String sourceRootPath,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        if (principal == null) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "unauthenticated", "Not authenticated");
        }
        return service.upload(file, sourceRootPath, principal.userId());
    }
}
