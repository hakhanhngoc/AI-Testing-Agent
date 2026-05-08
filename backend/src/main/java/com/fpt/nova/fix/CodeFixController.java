package com.fpt.nova.fix;

import com.fpt.nova.common.exception.ApiException;
import com.fpt.nova.common.security.UserPrincipal;
import com.fpt.nova.fix.dto.CodeFixDecisionRequest;
import com.fpt.nova.fix.dto.CodeFixDetail;
import com.fpt.nova.fix.dto.CodeFixSummary;
import com.fpt.nova.usage.model.ActionType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/fixes")
@RequiredArgsConstructor
public class CodeFixController {

    private final CodeFixService service;
    private final CodeFixGenerationService generationService;

    /** Latest suggestion for a test result (FE polls this to know if auto-trigger landed yet). */
    @GetMapping("/by-test-result/{testResultId}")
    public ResponseEntity<CodeFixDetail> latestForTestResult(@PathVariable UUID testResultId) {
        return service.findLatestForTestResult(testResultId)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.noContent().build());
    }

    /** All suggestions across an execution (for the Results detail screen). */
    @GetMapping("/by-execution/{executionId}")
    public List<CodeFixSummary> byExecution(@PathVariable UUID executionId) {
        return service.findByExecutionId(executionId);
    }

    @GetMapping("/{id}")
    public CodeFixDetail get(@PathVariable UUID id) {
        return service.findById(id);
    }

    /**
     * US-6.1 — Generate a fix suggestion for a failed test result.
     *
     * <p>The FE calls this:
     * <ol>
     *   <li>Auto-trigger on detail-page load when status=FAILED and no
     *       prior suggestion exists. Tracked as FIX_SUGGESTION_AUTO.</li>
     *   <li>Retry button (US-6.1 AC4). Tracked as FIX_SUGGESTION_RETRY.</li>
     * </ol>
     *
     * The action type is picked by inspecting whether a suggestion
     * already exists for this test result — first call = AUTO,
     * subsequent calls = RETRY. Each call produces a fresh row; the
     * FE always shows the most recent one.
     */
    @PostMapping("/generate")
    public CodeFixDetail generate(
            @RequestParam UUID testResultId,
            @AuthenticationPrincipal UserPrincipal principal,
            HttpServletRequest request
    ) {
        if (principal == null) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "unauthenticated", "Not authenticated");
        }
        ActionType actionType = service.findLatestForTestResult(testResultId).isPresent()
                ? ActionType.FIX_SUGGESTION_RETRY
                : ActionType.FIX_SUGGESTION_AUTO;
        return generationService.generate(
                testResultId,
                principal.userId(),
                request.getRemoteAddr(),
                request.getHeader("User-Agent"),
                actionType
        );
    }

    /** Developer marks the suggestion as ACCEPTED (after manual apply) or REJECTED. */
    @PatchMapping("/{id}")
    public CodeFixDetail decide(
            @PathVariable UUID id,
            @Valid @RequestBody CodeFixDecisionRequest req,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        if (principal == null) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "unauthenticated", "Not authenticated");
        }
        return service.decide(id, req, principal.userId());
    }

    /** Download the unified diff as a .patch file for `git apply` (US-6.2). */
    @GetMapping(value = "/{id}/patch", produces = MediaType.TEXT_PLAIN_VALUE)
    public ResponseEntity<String> downloadPatch(@PathVariable UUID id) {
        var fix = service.findById(id);
        String body = fix.patchContent() != null && !fix.patchContent().isBlank()
                ? fix.patchContent()
                : "# No diff content available — use the Copy buttons on the suggestion page instead.\n";
        String filename = "nova-fix-" + id + ".patch";
        return ResponseEntity.ok()
                .header("Content-Disposition", "attachment; filename=\"" + filename + "\"")
                .body(body);
    }
}
