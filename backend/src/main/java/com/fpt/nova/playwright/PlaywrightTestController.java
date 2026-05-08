package com.fpt.nova.playwright;

import com.fpt.nova.common.exception.ApiException;
import com.fpt.nova.common.security.UserPrincipal;
import com.fpt.nova.common.web.PagedResponse;
import com.fpt.nova.playwright.dto.PlaywrightGenerateRequest;
import com.fpt.nova.playwright.dto.PlaywrightGenerateResponse;
import com.fpt.nova.playwright.dto.PlaywrightTestDetail;
import com.fpt.nova.playwright.dto.PlaywrightTestSummary;
import com.fpt.nova.playwright.dto.PlaywrightUpdateRequest;
import com.fpt.nova.playwright.model.PlaywrightTestStatus;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/playwright")
@RequiredArgsConstructor
public class PlaywrightTestController {

    private final PlaywrightTestService service;
    private final PlaywrightTestGenerationService generationService;

    @GetMapping
    public PagedResponse<PlaywrightTestSummary> list(
            @RequestParam(required = false) UUID testCaseId,
            @RequestParam(required = false) UUID scenarioId,
            @RequestParam(required = false) List<PlaywrightTestStatus> status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return service.list(testCaseId, scenarioId, status, page, size);
    }

    /** A3 Playwright JSON generation (US-4.1). Parent scenario must be APPROVED. */
    @PostMapping("/generate")
    public PlaywrightGenerateResponse generate(
            @Valid @RequestBody PlaywrightGenerateRequest req,
            @AuthenticationPrincipal UserPrincipal principal,
            HttpServletRequest request
    ) {
        if (principal == null) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "unauthenticated", "Not authenticated");
        }
        return generationService.generate(
                req.testCaseId(),
                req.baseUrl(),
                principal.userId(),
                request.getRemoteAddr(),
                request.getHeader("User-Agent")
        );
    }

    @GetMapping("/{id}")
    public PlaywrightTestDetail get(@PathVariable UUID id) {
        return service.findById(id);
    }

    /** US-4.3 — partial update with schema validation. */
    @PatchMapping("/{id}")
    public PlaywrightTestDetail update(
            @PathVariable UUID id,
            @Valid @RequestBody PlaywrightUpdateRequest patch
    ) {
        return service.update(id, patch);
    }
}
