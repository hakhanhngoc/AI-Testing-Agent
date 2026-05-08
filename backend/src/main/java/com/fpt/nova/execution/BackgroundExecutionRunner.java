package com.fpt.nova.execution;

import com.fpt.nova.common.config.AsyncConfig;
import com.fpt.nova.common.httpclient.RunnerClient;
import com.fpt.nova.execution.model.ExecutionStatus;
import com.fpt.nova.usage.ActionTrackingService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;

/**
 * Phase 2 Sprint 3: off-thread runner of a single test execution.
 *
 * <p>Lives in its own Spring bean so {@code @Async} works through the
 * proxy when called from {@link ExecutionService}. The transactional
 * boundary on {@link #runInBackground} is intentionally narrower than
 * the synchronous path — only the per-execution updates participate in
 * a transaction; the long HTTP call to the runner happens outside any
 * TX so we don't hold a JPA connection for the duration of the test.
 *
 * <p>Failure modes:
 * <ul>
 *   <li>Runner unreachable / 5xx -> execution flips ERROR with the
 *       error message in {@code logsUrl}; user_action FAILED.</li>
 *   <li>Validation rejected -> same, with validationFailed=true marker
 *       in the runner response so the UI can colour it differently.</li>
 *   <li>Worker thread crash -> uncaught exception is logged; execution
 *       row stays RUNNING. P2-S4 will add a janitor that times out
 *       executions stuck in RUNNING for &gt; cap+slack minutes.</li>
 * </ul>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class BackgroundExecutionRunner {

    private final ExecutionService executionService;
    private final TestExecutionRepository executionRepository;
    private final ResponsePersister responsePersister;
    private final RunnerClient runnerClient;
    private final ActionTrackingService tracking;

    @Async(AsyncConfig.EXECUTION_RUNNER)
    public void runInBackground(
            UUID executionId,
            UUID userActionId,
            String mode,
            Map<String, Object> playwrightJson,
            Map<String, Object> runnerEnv
    ) {
        log.info("execution.async_started executionId={} userActionId={}",
                executionId, userActionId);

        markRunning(executionId);

        Map<String, Object> resp;
        try {
            resp = runnerClient.execute(executionId, userActionId, mode, playwrightJson, runnerEnv);
        } catch (RuntimeException e) {
            log.warn("execution.async_runner_failed executionId={} error={}",
                    executionId, e.getMessage());
            executionService.markErrored(executionId,
                    "--- background runner error ---\n" + e.getMessage());
            tracking.fail(userActionId, e.getMessage());
            return;
        }

        try {
            responsePersister.applyAndPersist(executionId, resp);
            tracking.complete(userActionId);
            log.info("execution.async_completed executionId={}", executionId);
        } catch (RuntimeException e) {
            log.error("execution.async_persist_failed executionId={}", executionId, e);
            executionService.markErrored(executionId,
                    "persist_failed: " + e.getMessage());
            tracking.fail(userActionId, e.getMessage());
        }
    }

    /**
     * QUEUED -> RUNNING transition. Lives here (not on ExecutionService)
     * because the async path is the only one that ever sees QUEUED in
     * the wild — sync dispatch flips through it inline before calling
     * the runner.
     */
    @Transactional
    void markRunning(UUID executionId) {
        executionRepository.findById(executionId).ifPresent(exec -> {
            exec.setStatus(ExecutionStatus.RUNNING);
            exec.setStartedAt(OffsetDateTime.now());
            executionRepository.save(exec);
        });
    }
}
