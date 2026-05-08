package com.fpt.nova.usage;

import com.fpt.nova.common.exception.ApiException;
import com.fpt.nova.usage.model.ActionStatus;
import com.fpt.nova.usage.model.ActionType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

/**
 * Core of the token-tracking hierarchy (NOVA_EXECUTION_PLAN.md §9.3).
 *
 * <pre>
 *   user_action
 *     └── (optional) pipeline_run
 *            └── llm_audit rows tagged with user_action_id
 * </pre>
 *
 * Every endpoint that triggers LLM work should:
 *   1. {@code startAction(...)} at the beginning of the handler
 *   2. propagate the returned id via {@code X-User-Action-ID} header to ai-agents
 *   3. call {@code complete(...)} on success or {@code fail(...)} on exception
 *
 * The Python side does NOT write to user_actions directly — it only writes
 * llm_audit rows via the internal ingest endpoint. Aggregation of totals
 * into user_actions is done here on {@link #complete(UUID)}.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ActionTrackingService {

    private final UserActionRepository userActionRepository;
    private final LlmAuditRepository llmAuditRepository;
    private final CostCapTracker costCapTracker;

    @Transactional
    public UUID startAction(UUID userId,
                            ActionType actionType,
                            String entityType,
                            UUID entityId,
                            String clientIp,
                            String userAgent) {
        // Phase 2 Sprint 3: per-user-per-day cost cap — only LLM-bound
        // actions are gated; DISPATCH_TO_RUNNER bypasses since it has
        // zero token cost.
        if (actionType.consumesLlmBudget()) {
            costCapTracker.assertWithinDayCap(userId);
        }

        var action = UserAction.builder()
                .userId(userId)
                .actionType(actionType)
                .entityType(entityType)
                .entityId(entityId)
                .status(ActionStatus.RUNNING)
                .startedAt(OffsetDateTime.now())
                .tokensInput(0)
                .tokensOutput(0)
                .tokensCached(0)
                .costUsd(BigDecimal.ZERO)
                .costSavedUsd(BigDecimal.ZERO)
                .clientIp(clientIp)
                .userAgent(userAgent)
                .build();
        userActionRepository.save(action);
        log.debug("action.started id={} type={} userId={}", action.getId(), actionType, userId);
        return action.getId();
    }

    /**
     * Mark an action complete. Aggregates token + cost totals from llm_audit
     * rows tagged with this action id so the dashboard queries are cheap.
     */
    @Transactional
    public UserAction complete(UUID actionId) {
        var action = load(actionId);
        if (action.getStatus() != ActionStatus.RUNNING) {
            log.warn("action.complete called on non-running action id={} status={}",
                    actionId, action.getStatus());
            return action;
        }
        aggregateInto(action);
        var now = OffsetDateTime.now();
        action.setStatus(ActionStatus.COMPLETED);
        action.setFinishedAt(now);
        action.setDurationMs(ChronoUnit.MILLIS.between(action.getStartedAt(), now));
        userActionRepository.save(action);
        // Phase 2 Sprint 3: increment per-user-per-day spend after the
        // action's cost is aggregated. Bypass for non-LLM actions whose
        // cost is always zero anyway — saves an extra Redis round-trip.
        if (action.getActionType() != null && action.getActionType().consumesLlmBudget()) {
            costCapTracker.recordSpend(action.getUserId(), action.getCostUsd());
        }
        log.debug("action.completed id={} tokensIn={} tokensOut={} cost=${}",
                action.getId(), action.getTokensInput(),
                action.getTokensOutput(), action.getCostUsd());
        return action;
    }

    @Transactional
    public UserAction fail(UUID actionId, String errorMessage) {
        var action = load(actionId);
        if (action.getStatus() != ActionStatus.RUNNING) return action;
        aggregateInto(action);   // failures may still have produced partial audit rows
        var now = OffsetDateTime.now();
        action.setStatus(ActionStatus.FAILED);
        action.setFinishedAt(now);
        action.setDurationMs(ChronoUnit.MILLIS.between(action.getStartedAt(), now));
        action.setErrorMessage(truncate(errorMessage, 2000));
        userActionRepository.save(action);
        // Failed actions still bill — partial LLM spend must count
        // against the cap so retries can't bypass the budget.
        if (action.getActionType() != null && action.getActionType().consumesLlmBudget()) {
            costCapTracker.recordSpend(action.getUserId(), action.getCostUsd());
        }
        log.debug("action.failed id={} error={}", action.getId(), errorMessage);
        return action;
    }

    /**
     * Internal entry point for llm_audit rows emitted by the Python service.
     * Expected to be called AFTER the startAction() of the parent action,
     * so the FK constraint is always satisfiable.
     */
    @Transactional
    public UUID recordLlmCall(LlmAudit audit) {
        if (audit.getUserActionId() == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "missing_user_action_id",
                    "llm_audit rows must carry a user_action_id");
        }
        // Guard: parent must exist. Avoids FK violations bubbling up as 500.
        if (!userActionRepository.existsById(audit.getUserActionId())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "unknown_user_action",
                    "user_action_id not found: " + audit.getUserActionId());
        }
        llmAuditRepository.save(audit);
        return audit.getId();
    }

    // ------------------------------------------------------------------

    private UserAction load(UUID id) {
        return userActionRepository.findById(id).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "user_action_not_found",
                        "user_action not found: " + id));
    }

    private void aggregateInto(UserAction action) {
        List<LlmAudit> rows = llmAuditRepository.findByUserActionIdOrderByCreatedAtAsc(action.getId());
        long in = 0, out = 0, cached = 0;
        BigDecimal cost = BigDecimal.ZERO;
        BigDecimal saved = BigDecimal.ZERO;
        for (var a : rows) {
            in  += a.getInputTokens();
            out += a.getOutputTokens();
            if (a.getCachedTokens() != null) cached += a.getCachedTokens();
            cost = cost.add(a.getCostUsd());
            if (a.isCachedHit() && a.getCachedTokens() != null) {
                // Rough "saved" estimate: cached-read tokens at output price would have cost cost/tokens * cached.
                // Without explicit provider pricing we record raw cache-hit bytes; the UI doesn't over-claim savings.
            }
        }
        action.setTokensInput(in);
        action.setTokensOutput(out);
        action.setTokensCached(cached);
        action.setCostUsd(cost);
        action.setCostSavedUsd(saved);
    }

    private static String truncate(String s, int max) {
        if (s == null) return null;
        return s.length() <= max ? s : s.substring(0, max);
    }
}
