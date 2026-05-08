package com.fpt.nova.fix;

import com.fpt.nova.common.exception.ApiException;
import com.fpt.nova.common.httpclient.AiAgentsClient;
import com.fpt.nova.execution.TestResult;
import com.fpt.nova.execution.TestResultRepository;
import com.fpt.nova.execution.model.TestResultStatus;
import com.fpt.nova.fix.dto.CodeFixDetail;
import com.fpt.nova.fix.model.CodeFixStatus;
import com.fpt.nova.fix.model.FailureCategory;
import com.fpt.nova.scenario.TestScenario;
import com.fpt.nova.testcase.TestCase;
import com.fpt.nova.usage.ActionTrackingService;
import com.fpt.nova.usage.model.ActionType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Orchestrates A4 code-fix suggestion (US-6.1 / US-6.2 / US-6.3).
 *
 * <ul>
 *   <li>Auto-trigger path (US-6.1): the dispatch flow calls
 *       {@link #generate(UUID, UUID, String, String, ActionType)} with
 *       {@code FIX_SUGGESTION_AUTO} immediately after a FAILED execution
 *       finishes. Errors here are logged and swallowed so the dispatch
 *       response is never blocked by an A4 hiccup.</li>
 *   <li>Retry path (US-6.1 AC4): the FE Retry button calls the same
 *       method with {@code FIX_SUGGESTION_RETRY}.</li>
 * </ul>
 *
 * Does NOT auto-apply the patch — per the auto-commit invariant in
 * CLAUDE.md, the suggestion ends up in code_fix_suggestions and the
 * developer either downloads the patch or copies the snippet.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CodeFixGenerationService {

    private final CodeFixSuggestionRepository repository;
    private final TestResultRepository testResultRepository;
    private final AiAgentsClient aiAgentsClient;
    private final ActionTrackingService tracking;

    @Transactional
    public CodeFixDetail generate(UUID testResultId,
                                  UUID userId,
                                  String clientIp,
                                  String userAgent,
                                  ActionType actionType) {
        TestResult result = testResultRepository.findById(testResultId).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "test_result_not_found",
                        "Test result not found: " + testResultId));

        // Only FAILED / ERROR results get a suggestion (US-6.1 AC1). PASSED
        // / SKIPPED are explicitly skipped — there's nothing to fix.
        if (result.getStatus() == TestResultStatus.PASSED
                || result.getStatus() == TestResultStatus.SKIPPED) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "test_result_not_failing",
                    "Code-fix suggestion only applies to FAILED/ERROR results (current: "
                            + result.getStatus() + ")");
        }

        UUID actionId = tracking.startAction(
                userId,
                actionType,
                "test_result",
                testResultId,
                clientIp,
                userAgent
        );

        try {
            Map<String, Object> ctx = failureContext(result);
            Map<String, Object> resp = aiAgentsClient.suggestFix(testResultId, ctx, actionId);

            @SuppressWarnings("unchecked")
            Map<String, Object> fix = (Map<String, Object>) resp.get("fix");
            if (fix == null || fix.isEmpty()) {
                throw new ApiException(HttpStatus.BAD_GATEWAY, "ai_agents_failed",
                        "A4 returned empty fix payload");
            }

            CodeFixSuggestion saved = repository.save(toEntity(fix, result));
            tracking.complete(actionId);
            return CodeFixDetail.from(saved);
        } catch (RuntimeException e) {
            tracking.fail(actionId, e.getMessage());
            throw e;
        }
    }

    /**
     * Auto-trigger wrapper used by ExecutionService after a FAILED dispatch.
     * Errors here are logged but never propagate — a broken A4 must not
     * fail the dispatch response that already wrote test_executions /
     * test_results successfully.
     */
    public void tryAutoGenerate(UUID testResultId, UUID userId, String clientIp, String userAgent) {
        try {
            generate(testResultId, userId, clientIp, userAgent, ActionType.FIX_SUGGESTION_AUTO);
        } catch (RuntimeException e) {
            log.warn("a4.auto_trigger_failed test_result_id={} reason={}",
                    testResultId, e.getMessage());
        }
    }

    // ---------------------------------------------------------------------

    private static CodeFixSuggestion toEntity(Map<String, Object> fix, TestResult result) {
        FailureCategory category = enumValueNullable(FailureCategory.class,
                str(fix, "failureCategory"));
        return CodeFixSuggestion.builder()
                .testResult(result)
                .sourceFilePath(stringOr(fix, "sourceFilePath", "(unknown)"))
                .lineRangeStart(intOrNull(fix, "lineRangeStart"))
                .lineRangeEnd(intOrNull(fix, "lineRangeEnd"))
                .failureCategory(category != null ? category : FailureCategory.OTHER)
                .originalCode(stringOr(fix, "originalCode", ""))
                .suggestedCode(stringOr(fix, "suggestedCode", ""))
                .explanation(str(fix, "explanation"))
                .patchContent(str(fix, "patchContent"))
                .status(CodeFixStatus.SUGGESTED)
                .build();
    }

    private static Map<String, Object> failureContext(TestResult r) {
        var m = new LinkedHashMap<String, Object>();
        m.put("status", r.getStatus() != null ? r.getStatus().name() : null);
        m.put("errorMessage", r.getErrorMessage());
        m.put("failedStepOrder", r.getFailedStepOrder());
        m.put("screenshotUrl", r.getScreenshotUrl());

        TestCase tc = r.getTestCase();
        if (tc != null) {
            m.put("testCaseTitle", tc.getTitle());
            m.put("testCasePrecondition", tc.getPrecondition());
            TestScenario s = tc.getScenario();
            if (s != null) {
                m.put("scenarioTitle", s.getTitle());
                m.put("scenarioModule", s.getModule());
                m.put("sourceFilePath", s.getSourceFilePath());
                m.put("sourceFunction", s.getSourceFunction());
            }
        }
        var exec = r.getExecution();
        if (exec != null && exec.getPlaywrightTest() != null) {
            Object suite = exec.getPlaywrightTest().getJsonContent() != null
                    ? exec.getPlaywrightTest().getJsonContent().get("testSuite") : null;
            if (suite instanceof String s) m.put("playwrightSuite", s);
        }
        return m;
    }

    private static String str(Map<String, Object> m, String key) {
        Object v = m.get(key);
        return v == null ? null : v.toString();
    }

    private static String stringOr(Map<String, Object> m, String key, String fallback) {
        String v = str(m, key);
        return v == null || v.isBlank() ? fallback : v;
    }

    private static Integer intOrNull(Map<String, Object> m, String key) {
        Object v = m.get(key);
        if (v instanceof Number n) return n.intValue();
        if (v instanceof String s) {
            try { return Integer.parseInt(s); } catch (NumberFormatException e) { return null; }
        }
        return null;
    }

    private static <E extends Enum<E>> E enumValueNullable(Class<E> cls, String raw) {
        if (raw == null || raw.isBlank()) return null;
        try { return Enum.valueOf(cls, raw.toUpperCase()); }
        catch (IllegalArgumentException e) { return null; }
    }
}
