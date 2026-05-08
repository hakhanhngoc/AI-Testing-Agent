package com.fpt.nova.usage;

import com.fpt.nova.common.exception.ApiException;
import com.fpt.nova.common.web.PagedResponse;
import com.fpt.nova.usage.dto.*;
import com.fpt.nova.usage.model.ActionType;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Read-side companion to ActionTrackingService — no mutation. */
@Service
@RequiredArgsConstructor
public class UsageQueryService {

    public enum Period { TODAY, WEEK, MONTH, CUSTOM }

    private final UserActionRepository userActionRepository;
    private final LlmAuditRepository llmAuditRepository;
    private final LlmAuditEncryption auditEncryption;

    @Transactional(readOnly = true)
    public UsageSummary summarize(UUID userId, Period period, LocalDate fromOpt, LocalDate toOpt) {
        var range = resolveRange(period, fromOpt, toOpt);
        var fromTs = range.from().atStartOfDay().atOffset(ZoneOffset.UTC);
        // End of day exclusive = next day start
        var toTs = range.to().plusDays(1).atStartOfDay().atOffset(ZoneOffset.UTC);

        Object[] agg = userActionRepository.aggregateInRange(userId, fromTs, toTs);
        Object[] row = unwrap(agg);
        var totals = new UsageSummary.Totals(
                asLong(row[0]),
                asLong(row[1]),
                asLong(row[2]),
                asLong(row[3]),
                asBigDecimal(row[4]),
                asBigDecimal(row[5])
        );

        var breakdownRows = userActionRepository.breakdownByAction(userId, fromTs, toTs);
        List<UsageSummary.ActionBreakdown> breakdown = new ArrayList<>(breakdownRows.size());
        for (Object[] r : breakdownRows) {
            breakdown.add(new UsageSummary.ActionBreakdown(
                    (ActionType) r[0],
                    asLong(r[1]),
                    asLong(r[2]),
                    asLong(r[3]),
                    asBigDecimal(r[4])
            ));
        }

        return new UsageSummary(
                new UsageSummary.Period(range.from(), range.to()),
                totals,
                breakdown
        );
    }

    @Transactional(readOnly = true)
    public PagedResponse<UserActionRow> listMine(UUID userId, int page, int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.max(1, Math.min(100, size));
        var result = userActionRepository.findByUserIdOrderByStartedAtDesc(
                userId, PageRequest.of(safePage, safeSize));
        return PagedResponse.from(result, UserActionRow::from);
    }

    @Transactional(readOnly = true)
    public UserActionDetail get(UUID userId, UUID actionId) {
        var ua = userActionRepository.findById(actionId).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "user_action_not_found",
                        "Action not found: " + actionId));
        if (!ua.getUserId().equals(userId)) {
            // Non-admin users can only see their own. Treat as 404 to avoid id probing.
            throw new ApiException(HttpStatus.NOT_FOUND, "user_action_not_found",
                    "Action not found: " + actionId);
        }
        var calls = llmAuditRepository.findByUserActionIdOrderByCreatedAtAsc(actionId)
                .stream()
                .map(a -> LlmCallRow.from(a, auditEncryption.decrypt(a.getUserPromptSample())))
                .toList();
        return new UserActionDetail(UserActionRow.from(ua), calls);
    }

    // ------------------------------------------------------------------
    // helpers
    // ------------------------------------------------------------------

    private record DateRange(LocalDate from, LocalDate to) {}

    private DateRange resolveRange(Period period, LocalDate from, LocalDate to) {
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        return switch (period) {
            case TODAY  -> new DateRange(today, today);
            case WEEK   -> new DateRange(today.minusDays(6), today);
            case MONTH  -> new DateRange(today.minusDays(29), today);
            case CUSTOM -> {
                if (from == null || to == null) {
                    throw new ApiException(HttpStatus.BAD_REQUEST, "custom_range_required",
                            "from and to are required when period=custom");
                }
                if (to.isBefore(from)) {
                    throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_range",
                            "to must be >= from");
                }
                yield new DateRange(from, to);
            }
        };
    }

    /** Hibernate returns Object[] directly, NOT wrapped; native queries wrap once. Be defensive. */
    private static Object[] unwrap(Object[] agg) {
        if (agg != null && agg.length == 1 && agg[0] instanceof Object[] inner) return inner;
        return agg;
    }

    private static long asLong(Object o) {
        if (o == null) return 0L;
        if (o instanceof Number n) return n.longValue();
        return Long.parseLong(o.toString());
    }

    private static BigDecimal asBigDecimal(Object o) {
        if (o == null) return BigDecimal.ZERO;
        if (o instanceof BigDecimal b) return b;
        if (o instanceof Number n) return BigDecimal.valueOf(n.doubleValue());
        return new BigDecimal(o.toString());
    }
}
