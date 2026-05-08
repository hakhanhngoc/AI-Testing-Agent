package com.fpt.nova.execution;

import com.fpt.nova.common.exception.ApiException;
import com.fpt.nova.common.httpclient.RunnerClient;
import com.fpt.nova.common.web.PagedResponse;
import com.fpt.nova.execution.dto.DashboardSummary;
import com.fpt.nova.execution.dto.DispatchRequest;
import com.fpt.nova.execution.dto.ExecutionDetail;
import com.fpt.nova.execution.dto.ExecutionSummary;
import com.fpt.nova.execution.dto.TestResultRow;
import com.fpt.nova.execution.model.ExecutionStatus;
import com.fpt.nova.execution.model.RunMode;
import com.fpt.nova.playwright.PlaywrightTest;
import com.fpt.nova.playwright.PlaywrightTestRepository;
import com.fpt.nova.settings.RunnerConfigService;
import com.fpt.nova.settings.dto.RunnerConfig;
import com.fpt.nova.usage.ActionTrackingService;
import com.fpt.nova.usage.model.ActionType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static com.fpt.nova.execution.ExecutionSpecifications.*;

/**
 * Test dispatch + execution lifecycle.
 *
 * <p>Two dispatch flavors:
 * <ul>
 *   <li>{@link #dispatch} — synchronous. Used by Full Pipeline (US-4.12)
 *       so the result modal can render the final status before the
 *       caller's HTTP response returns.</li>
 *   <li>{@link #createQueuedExecution} — Phase 2 Sprint 3 async path.
 *       Persists the QUEUED row + user_action and returns the detail
 *       so the controller can fire {@link BackgroundExecutionRunner}
 *       and respond with 202 immediately.</li>
 * </ul>
 *
 * Both paths converge on {@link ResponsePersister} so the rules for
 * mapping the runner response into {@code test_results} live in one
 * place.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ExecutionService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final int MAX_LOG_CHARS = 60_000;

    private final TestExecutionRepository executionRepository;
    private final TestResultRepository resultRepository;
    private final PlaywrightTestRepository playwrightRepository;
    private final RunnerClient runnerClient;
    private final RunnerConfigService runnerConfigService;
    private final ActionTrackingService tracking;
    private final ResponsePersister responsePersister;

    // ---------------------------------------------------------------------
    // Sync dispatch (Full Pipeline) — caller blocks until the runner finishes
    // ---------------------------------------------------------------------

    @Transactional
    public ExecutionDetail dispatch(UUID playwrightTestId,
                                    DispatchRequest req,
                                    UUID userId,
                                    String clientIp,
                                    String userAgent) {
        var prepared = prepareExecution(playwrightTestId, req, userId, clientIp, userAgent);
        TestExecution exec = prepared.execution;
        UUID actionId = prepared.actionId;

        exec.setStatus(ExecutionStatus.RUNNING);
        exec.setStartedAt(OffsetDateTime.now());
        executionRepository.save(exec);

        try {
            Map<String, Object> resp = runnerClient.execute(
                    exec.getId(),
                    actionId,
                    exec.getRunMode().name(),
                    prepared.playwrightTest.getJsonContent(),
                    prepared.runnerEnv
            );
            responsePersister.applyAndPersist(exec.getId(), resp);
            tracking.complete(actionId);
            return findById(exec.getId());
        } catch (RuntimeException e) {
            markErrored(exec.getId(), "error: " + e.getMessage());
            tracking.fail(actionId, e.getMessage());
            throw e;
        }
    }

    // ---------------------------------------------------------------------
    // Async dispatch — returns the QUEUED row immediately; caller fires bg
    // ---------------------------------------------------------------------

    /**
     * Creates the {@code test_executions} QUEUED row + DISPATCH_TO_RUNNER
     * user_action. Returns enough context for the controller to invoke
     * {@link BackgroundExecutionRunner#runInBackground} after the
     * surrounding TX commits.
     */
    @Transactional
    public AsyncDispatchHandle createQueuedExecution(UUID playwrightTestId,
                                                     DispatchRequest req,
                                                     UUID userId,
                                                     String clientIp,
                                                     String userAgent) {
        var prepared = prepareExecution(playwrightTestId, req, userId, clientIp, userAgent);
        return new AsyncDispatchHandle(
                ExecutionDetail.from(prepared.execution, List.of()),
                prepared.actionId,
                prepared.playwrightTest.getJsonContent(),
                prepared.runnerEnv,
                prepared.execution.getRunMode().name()
        );
    }

    /**
     * Bundle returned by {@link #createQueuedExecution}; consumed by the
     * controller to invoke the background runner without re-reading the
     * row.
     */
    public record AsyncDispatchHandle(
            ExecutionDetail detail,
            UUID userActionId,
            Map<String, Object> playwrightJson,
            Map<String, Object> runnerEnv,
            String mode
    ) {}

    // ---------------------------------------------------------------------
    // Shared preparation: validates, builds env, persists QUEUED row + action
    // ---------------------------------------------------------------------

    private record PreparedExecution(
            TestExecution execution,
            PlaywrightTest playwrightTest,
            UUID actionId,
            Map<String, Object> runnerEnv
    ) {}

    private PreparedExecution prepareExecution(UUID playwrightTestId,
                                               DispatchRequest req,
                                               UUID userId,
                                               String clientIp,
                                               String userAgent) {
        PlaywrightTest pw = playwrightRepository.findById(playwrightTestId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND,
                        "playwright_test_not_found",
                        "Playwright test not found: " + playwrightTestId));

        if (pw.getJsonContent() == null || pw.getJsonContent().isEmpty()) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "playwright_json_empty",
                    "Playwright test has no JSON payload");
        }

        RunnerConfig cfg = runnerConfigService.load();

        RunMode mode = req != null && req.mode() != null ? req.mode() : RunMode.silent;
        String browser = pickString(req != null ? req.browser() : null, cfg.browser());
        boolean headless = pickBoolean(req != null ? req.headless() : null,
                cfg.headless() != null ? cfg.headless() : true);
        int viewportW = pickInt(req != null ? req.viewportWidth() : null,
                cfg.viewportWidth() != null ? cfg.viewportWidth() : 1280);
        int viewportH = pickInt(req != null ? req.viewportHeight() : null,
                cfg.viewportHeight() != null ? cfg.viewportHeight() : 720);

        TestExecution exec = executionRepository.save(TestExecution.builder()
                .playwrightTest(pw)
                .status(ExecutionStatus.QUEUED)
                .runMode(mode)
                .browserType(browser)
                .viewportW(viewportW)
                .viewportH(viewportH)
                .dispatchedBy(userId)
                .build());

        UUID actionId = tracking.startAction(
                userId,
                ActionType.DISPATCH_TO_RUNNER,
                "test_execution",
                exec.getId(),
                clientIp,
                userAgent
        );

        Map<String, Object> runnerEnv = new LinkedHashMap<>();
        runnerEnv.put("browser", browser);
        runnerEnv.put("headless", headless);
        runnerEnv.put("viewportWidth", viewportW);
        runnerEnv.put("viewportHeight", viewportH);
        if (cfg.testTimeoutMs() != null) runnerEnv.put("testTimeoutMs", cfg.testTimeoutMs());
        if (cfg.actionTimeoutMs() != null) runnerEnv.put("actionTimeoutMs", cfg.actionTimeoutMs());
        if (cfg.captureScreenshots() != null)
            runnerEnv.put("captureScreenshots", cfg.captureScreenshots());

        return new PreparedExecution(exec, pw, actionId, runnerEnv);
    }

    @Transactional
    public void markErrored(UUID executionId, String message) {
        executionRepository.findById(executionId).ifPresent(exec -> {
            exec.setStatus(ExecutionStatus.ERROR);
            exec.setCompletedAt(OffsetDateTime.now());
            if (exec.getStartedAt() != null) {
                exec.setDurationMs(java.time.Duration.between(
                        exec.getStartedAt(), exec.getCompletedAt()).toMillis());
            }
            String existing = exec.getLogsUrl() == null ? "" : exec.getLogsUrl();
            String suffix = existing.isEmpty() ? "" : "\n";
            exec.setLogsUrl(truncate(existing + suffix + message));
            executionRepository.save(exec);
        });
    }

    // ---------------------------------------------------------------------
    // Read-side
    // ---------------------------------------------------------------------

    @Transactional(readOnly = true)
    public PagedResponse<ExecutionSummary> list(
            UUID playwrightTestId,
            UUID testCaseId,
            UUID scenarioId,
            Collection<ExecutionStatus> statuses,
            int page,
            int size
    ) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), MAX_PAGE_SIZE);

        var spec = allOf(
                playwrightTestId(playwrightTestId),
                testCaseId(testCaseId),
                scenarioId(scenarioId),
                statusIn(statuses)
        );
        var pageable = PageRequest.of(safePage, safeSize,
                Sort.by(Sort.Direction.DESC, "createdAt"));
        var result = executionRepository.findAll(spec, pageable);
        return PagedResponse.from(result, ExecutionSummary::from);
    }

    @Transactional(readOnly = true)
    public ExecutionDetail findById(UUID id) {
        var exec = executionRepository.findById(id).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "execution_not_found",
                        "Execution not found: " + id));
        return ExecutionDetail.from(exec, loadResultRows(id));
    }

    @Transactional(readOnly = true)
    public DashboardSummary summary(int days) {
        int safeDays = Math.min(Math.max(1, days), 90);
        OffsetDateTime since = OffsetDateTime.now().minusDays(safeDays);
        long total = executionRepository.countAllSince(since);
        long passed = executionRepository.countByStatusSince(ExecutionStatus.PASSED, since);
        long failed = executionRepository.countByStatusSince(ExecutionStatus.FAILED, since);
        long errored = executionRepository.countByStatusSince(ExecutionStatus.ERROR, since);
        Double avg = executionRepository.avgDurationSince(since);
        double passRate = total == 0 ? 0.0 : (double) passed / (double) total;
        return new DashboardSummary(total, passed, failed, errored, passRate,
                avg != null ? avg.longValue() : null);
    }

    @Transactional(readOnly = true)
    public List<ExecutionSummary> recentFailures() {
        var failed = executionRepository.findTop20ByStatusOrderByCreatedAtDesc(ExecutionStatus.FAILED);
        return failed.stream().map(ExecutionSummary::from).toList();
    }

    // ---------------------------------------------------------------------

    private List<TestResultRow> loadResultRows(UUID executionId) {
        var rows = resultRepository.findByExecutionIdOrderByCreatedAtAsc(executionId);
        var out = new ArrayList<TestResultRow>(rows.size());
        for (var r : rows) out.add(TestResultRow.from(r));
        return out;
    }

    private static String pickString(String preferred, String fallback) {
        return preferred != null && !preferred.isBlank() ? preferred : fallback;
    }

    private static boolean pickBoolean(Boolean preferred, boolean fallback) {
        return preferred != null ? preferred : fallback;
    }

    private static int pickInt(Integer preferred, int fallback) {
        return preferred != null ? preferred : fallback;
    }

    private static String truncate(String s) {
        if (s == null) return null;
        return s.length() > MAX_LOG_CHARS ? s.substring(0, MAX_LOG_CHARS) + "\n…(truncated)" : s;
    }
}
