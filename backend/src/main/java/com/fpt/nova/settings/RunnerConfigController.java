package com.fpt.nova.settings;

import com.fpt.nova.common.exception.ApiException;
import com.fpt.nova.common.security.UserPrincipal;
import com.fpt.nova.settings.dto.RunnerConfig;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/settings/runner")
@RequiredArgsConstructor
public class RunnerConfigController {

    private final RunnerConfigService service;

    @GetMapping
    public RunnerConfig current() {
        return service.load();
    }

    @PatchMapping
    @PreAuthorize("hasAnyRole('QA_LEAD', 'ADMIN')")
    public RunnerConfig update(
            @Valid @RequestBody RunnerConfig payload,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        if (principal == null) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "unauthenticated", "Not authenticated");
        }
        return service.update(payload, principal.userId());
    }
}
