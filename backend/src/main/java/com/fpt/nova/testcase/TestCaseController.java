package com.fpt.nova.testcase;

import com.fpt.nova.common.exception.ApiException;
import com.fpt.nova.common.security.UserPrincipal;
import com.fpt.nova.common.web.PagedResponse;
import com.fpt.nova.scenario.model.GeneratedBy;
import com.fpt.nova.testcase.dto.TestCaseGenerateRequest;
import com.fpt.nova.testcase.dto.TestCaseGenerateResponse;
import com.fpt.nova.testcase.dto.TestCaseSummary;
import com.fpt.nova.testcase.dto.TestCaseUpdateRequest;
import com.fpt.nova.testcase.model.TestCasePriority;
import com.fpt.nova.testcase.model.TestCaseStatus;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/testcases")
@RequiredArgsConstructor
public class TestCaseController {

    private final TestCaseService service;
    private final TestCaseGenerationService generationService;

    @GetMapping
    public PagedResponse<TestCaseSummary> list(
            @RequestParam(required = false) UUID scenarioId,
            @RequestParam(required = false) List<TestCaseStatus> status,
            @RequestParam(required = false) List<TestCasePriority> priority,
            @RequestParam(required = false) GeneratedBy generatedBy,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return service.list(scenarioId, status, priority, generatedBy, search, page, size);
    }

    /** A2 test case generation (US-2.2). Source scenario must be APPROVED. */
    @PostMapping("/generate")
    public TestCaseGenerateResponse generate(
            @Valid @RequestBody TestCaseGenerateRequest req,
            @AuthenticationPrincipal UserPrincipal principal,
            HttpServletRequest request
    ) {
        if (principal == null) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "unauthenticated", "Not authenticated");
        }
        return generationService.generate(
                req.scenarioId(),
                principal.userId(),
                request.getRemoteAddr(),
                request.getHeader("User-Agent")
        );
    }

    @GetMapping("/{id}")
    public TestCaseSummary get(@PathVariable UUID id) {
        return service.findById(id);
    }

    /** US-2.4 — partial update. */
    @PatchMapping("/{id}")
    public TestCaseSummary update(
            @PathVariable UUID id,
            @Valid @RequestBody TestCaseUpdateRequest patch
    ) {
        return service.update(id, patch);
    }
}
