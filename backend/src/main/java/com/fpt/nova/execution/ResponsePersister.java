package com.fpt.nova.execution;

import com.fpt.nova.common.exception.ApiException;
import com.fpt.nova.execution.model.ExecutionStatus;
import com.fpt.nova.execution.model.TestResultStatus;
import com.fpt.nova.playwright.PlaywrightTest;
import com.fpt.nova.testcase.TestCase;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Phase 2 Sprint 3: extracted from {@link ExecutionService} so both the
 * synchronous dispatch path (used by Full Pipeline) and the new async
 * {@link BackgroundExecutionRunner} can share the same persistence
 * code. The runner's HTTP response shape — and therefore the rules
 * for mapping to {@code test_executions} / {@code test_results} — is
 * authoritative; keep it in one place.
 *
 * <p>Per-test result handling follows P2-S1.5: parse the runner's
 * {@code tests[]} array when present, otherwise mirror the top-level
 * status. Per-test screenshot URLs are correlated by attachment
 * basename against the uploaded MinIO artifact list.
 */
@Component
@RequiredArgsConstructor
public class ResponsePersister {

    private static final int MAX_LOG_CHARS = 60_000;

    private final TestExecutionRepository executionRepository;
    private final TestResultRepository resultRepository;

    /**
     * Apply a runner response onto the given execution. Loads the
     * execution + playwrightTest fresh so we don't carry stale state
     * across thread boundaries when invoked from the async path.
     */
    @SuppressWarnings("unchecked")
    @Transactional
    public void applyAndPersist(UUID executionId, Map<String, Object> resp) {
        TestExecution exec = executionRepository.findById(executionId).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "execution_not_found",
                        "Execution not found: " + executionId));
        PlaywrightTest pw = exec.getPlaywrightTest();

        String runnerStatus = (String) resp.getOrDefault("status", "ERROR");
        ExecutionStatus status = parseStatus(runnerStatus);
        Long duration = ((Number) resp.getOrDefault("durationMs", 0)).longValue();

        String stdout = (String) resp.getOrDefault("stdout", "");
        String stderr = (String) resp.getOrDefault("stderr", "");
        String combinedLogs = truncate("--- stdout ---\n" + stdout + "\n--- stderr ---\n" + stderr);

        List<Map<String, Object>> artifacts = (List<Map<String, Object>>) resp.getOrDefault(
                "artifacts", List.of());
        String firstTraceUrl = artifacts.stream()
                .filter(a -> "trace".equals(a.get("type")))
                .map(a -> (String) a.get("url"))
                .findFirst().orElse(null);
        String firstVideoUrl = artifacts.stream()
                .filter(a -> "video".equals(a.get("type")))
                .map(a -> (String) a.get("url"))
                .findFirst().orElse(null);

        exec.setStatus(status);
        exec.setCompletedAt(OffsetDateTime.now());
        exec.setDurationMs(duration);
        exec.setLogsUrl(combinedLogs);
        exec.setTraceUrl(firstTraceUrl);
        exec.setVideoUrl(firstVideoUrl);
        executionRepository.save(exec);

        List<Map<String, Object>> parsedTests = (List<Map<String, Object>>) resp.getOrDefault(
                "tests", List.of());
        if (!parsedTests.isEmpty()) {
            persistPerTestResults(exec, pw.getTestCase(), parsedTests, artifacts);
        } else {
            persistMirroredResult(exec, pw, status, stdout, stderr, artifacts);
        }
    }

    private void persistPerTestResults(TestExecution exec,
                                       TestCase tc,
                                       List<Map<String, Object>> parsedTests,
                                       List<Map<String, Object>> artifacts) {
        for (Map<String, Object> t : parsedTests) {
            String name = (String) t.getOrDefault("name", "(unnamed test)");
            String runnerTestStatus = (String) t.getOrDefault("status", "ERROR");
            TestResultStatus resultStatus = parseResultStatus(runnerTestStatus);
            String errorMessage = (String) t.get("errorMessage");
            Number failedStepOrderRaw = (Number) t.get("failedStepOrder");
            Integer failedStepOrder = failedStepOrderRaw != null ? failedStepOrderRaw.intValue() : null;
            long durationMs = ((Number) t.getOrDefault("durationMs", 0)).longValue();

            @SuppressWarnings("unchecked")
            List<String> attachmentBasenames = (List<String>) t.getOrDefault(
                    "attachmentBasenames", List.of());
            String screenshotUrl = pickScreenshotByBasename(artifacts, attachmentBasenames);

            String body = errorMessage != null ? errorMessage : "";
            String header = "[" + name + "] (" + durationMs + " ms)";
            String fullError = resultStatus == TestResultStatus.PASSED
                    ? null
                    : truncate(header + (body.isBlank() ? "" : "\n" + body));

            TestResult row = TestResult.builder()
                    .execution(exec)
                    .testCase(tc)
                    .status(resultStatus)
                    .failedStepOrder(failedStepOrder)
                    .errorMessage(fullError)
                    .screenshotUrl(screenshotUrl)
                    .build();
            resultRepository.save(row);
        }
    }

    private void persistMirroredResult(TestExecution exec, PlaywrightTest pw,
                                       ExecutionStatus status, String stdout, String stderr,
                                       List<Map<String, Object>> artifacts) {
        TestResultStatus resultStatus = mirrorStatus(status);
        String firstScreenshotUrl = artifacts.stream()
                .filter(a -> "screenshot".equals(a.get("type")))
                .map(a -> (String) a.get("url"))
                .findFirst().orElse(null);

        Object testsObj = pw.getJsonContent().get("tests");
        int testCount = 0;
        if (testsObj instanceof List<?> list) testCount = list.size();
        if (testCount == 0) testCount = 1;

        for (int i = 0; i < testCount; i++) {
            String errorMessage = resultStatus == TestResultStatus.PASSED ? null
                    : truncate(stderr.isBlank() ? stdout : stderr);
            TestResult row = TestResult.builder()
                    .execution(exec)
                    .testCase(pw.getTestCase())
                    .status(resultStatus)
                    .errorMessage(errorMessage)
                    .screenshotUrl(firstScreenshotUrl)
                    .build();
            resultRepository.save(row);
        }
    }

    // ---------------------------------------------------------------------

    private static ExecutionStatus parseStatus(String runnerStatus) {
        if (runnerStatus == null) return ExecutionStatus.ERROR;
        try {
            return ExecutionStatus.valueOf(runnerStatus.toUpperCase());
        } catch (IllegalArgumentException e) {
            return ExecutionStatus.ERROR;
        }
    }

    private static TestResultStatus parseResultStatus(String runner) {
        if (runner == null) return TestResultStatus.ERROR;
        try {
            return TestResultStatus.valueOf(runner.toUpperCase());
        } catch (IllegalArgumentException e) {
            return TestResultStatus.ERROR;
        }
    }

    private static TestResultStatus mirrorStatus(ExecutionStatus s) {
        return switch (s) {
            case PASSED -> TestResultStatus.PASSED;
            case FAILED -> TestResultStatus.FAILED;
            case ERROR  -> TestResultStatus.ERROR;
            default     -> TestResultStatus.SKIPPED;
        };
    }

    private static String pickScreenshotByBasename(List<Map<String, Object>> artifacts,
                                                    List<String> attachmentBasenames) {
        if (attachmentBasenames == null || attachmentBasenames.isEmpty()) {
            return artifacts.stream()
                    .filter(a -> "screenshot".equals(a.get("type")))
                    .map(a -> (String) a.get("url"))
                    .findFirst().orElse(null);
        }
        for (Map<String, Object> a : artifacts) {
            if (!"screenshot".equals(a.get("type"))) continue;
            String filename = (String) a.get("filename");
            if (filename == null) continue;
            int slash = filename.lastIndexOf('/');
            String base = slash >= 0 ? filename.substring(slash + 1) : filename;
            if (attachmentBasenames.contains(base)) {
                return (String) a.get("url");
            }
        }
        return artifacts.stream()
                .filter(a -> "screenshot".equals(a.get("type")))
                .map(a -> (String) a.get("url"))
                .findFirst().orElse(null);
    }

    private static String truncate(String s) {
        if (s == null) return null;
        return s.length() > MAX_LOG_CHARS
                ? s.substring(0, MAX_LOG_CHARS) + "\n…(truncated)"
                : s;
    }
}
