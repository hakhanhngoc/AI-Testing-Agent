package com.fpt.nova.execution;

import com.fpt.nova.common.exception.ApiException;
import com.fpt.nova.common.security.UserPrincipal;
import com.fpt.nova.common.web.PagedResponse;
import com.fpt.nova.execution.dto.DashboardSummary;
import com.fpt.nova.execution.dto.DispatchRequest;
import com.fpt.nova.execution.dto.ExecutionDetail;
import com.fpt.nova.execution.dto.ExecutionSummary;
import com.fpt.nova.execution.model.ExecutionStatus;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
public class ExecutionController {

    private final ExecutionService service;
    private final BackgroundExecutionRunner backgroundExecutionRunner;

    /**
     * US-4.4 + Phase 2 Sprint 3 — async dispatch.
     *
     * <p>Returns 202 with the QUEUED execution detail immediately. The
     * runner call happens on the {@code executionRunner} thread pool;
     * the FE polls {@link #get} until status leaves QUEUED/RUNNING.
     *
     * <p>Full Pipeline (POST /api/pipeline/run-full) bypasses this and
     * uses {@link ExecutionService#dispatch} directly because its
     * result modal needs the final status before responding.
     */
    @PostMapping("/api/playwright/{id}/dispatch")
    public ResponseEntity<ExecutionDetail> dispatch(
            @PathVariable("id") UUID playwrightTestId,
            @Valid @RequestBody(required = false) DispatchRequest req,
            @AuthenticationPrincipal UserPrincipal principal,
            HttpServletRequest request
    ) {
        if (principal == null) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "unauthenticated", "Not authenticated");
        }
        var handle = service.createQueuedExecution(
                playwrightTestId,
                req,
                principal.userId(),
                request.getRemoteAddr(),
                request.getHeader("User-Agent")
        );
        // Fire-and-forget. The QUEUED row + user_action are already
        // committed when this controller method returns its body, so
        // the @Async worker on a separate thread can safely re-load the
        // execution from its own transaction.
        backgroundExecutionRunner.runInBackground(
                handle.detail().id(),
                handle.userActionId(),
                handle.mode(),
                handle.playwrightJson(),
                handle.runnerEnv()
        );
        return ResponseEntity.accepted().body(handle.detail());
    }

    @GetMapping("/api/executions")
    public PagedResponse<ExecutionSummary> list(
            @RequestParam(required = false) UUID playwrightTestId,
            @RequestParam(required = false) UUID testCaseId,
            @RequestParam(required = false) UUID scenarioId,
            @RequestParam(required = false) List<ExecutionStatus> status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return service.list(playwrightTestId, testCaseId, scenarioId, status, page, size);
    }

    @GetMapping("/api/executions/{id}")
    public ExecutionDetail get(@PathVariable UUID id) {
        return service.findById(id);
    }

    /** US-5.1 — KPI block for the dashboard. Default 7 days. */
    @GetMapping("/api/executions/summary")
    public DashboardSummary summary(@RequestParam(defaultValue = "7") int days) {
        return service.summary(days);
    }

    /** US-5.2 — recent failures (top 20). */
    @GetMapping("/api/executions/failures")
    public List<ExecutionSummary> recentFailures() {
        return service.recentFailures();
    }
}
