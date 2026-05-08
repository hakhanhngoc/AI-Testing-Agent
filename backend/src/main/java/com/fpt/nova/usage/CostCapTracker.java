package com.fpt.nova.usage;

import com.fpt.nova.common.config.NovaProperties;
import com.fpt.nova.common.exception.ApiException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;

/**
 * Phase 2 Sprint 3: per-user-per-day LLM cost cap (BE side).
 *
 * <p>Stores running spend in Redis under
 * {@code nova:cost:user:<userId>:<UTC date>}. Each LLM-triggering
 * {@link com.fpt.nova.usage.ActionTrackingService#complete} call adds
 * its action's {@code cost_usd} to the counter; each
 * {@link com.fpt.nova.usage.ActionTrackingService#startAction} call
 * pre-checks the counter against
 * {@code nova.llm.cost-cap-per-user-per-day-usd} and throws 429 when
 * the daily budget is already exhausted.
 *
 * <p>Counter rounds to 6 decimals (matching the audit row precision)
 * and uses Redis {@code INCRBYFLOAT} for atomic accumulation. Keys
 * expire 25h after creation so the next-day's first call never sees
 * a stale total carried over from the previous UTC day.
 *
 * <p>Pairs with {@code LlmCostGuard} on the Python ai-agents side
 * (per-run cap, P2-S2.1). Both are advisory: a misconfigured zero
 * cap disables the check rather than blocking everything.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CostCapTracker {

    private static final String KEY_PREFIX = "nova:cost:user:";
    private static final Duration KEY_TTL = Duration.ofHours(25);

    private final StringRedisTemplate redis;
    private final NovaProperties props;

    /**
     * Pre-action check. Throws 429 when the user's already-realized spend
     * for the current UTC day exceeds the cap. Action types that don't
     * consume LLM budget (e.g. DISPATCH_TO_RUNNER) should bypass this.
     */
    public void assertWithinDayCap(UUID userId) {
        if (userId == null) return;
        double cap = props.getLlm().getCostCapPerUserPerDayUsd();
        if (cap <= 0) return;  // disabled

        String key = keyFor(userId);
        double current = readSpend(key);
        if (current >= cap) {
            log.warn("cost_cap.user_day_block userId={} spent=${} cap=${}",
                    userId, current, cap);
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS,
                    "cost_cap_user_day_exceeded",
                    String.format(
                            "Daily LLM budget exhausted. Spent $%.4f of $%.2f cap (resets at UTC midnight).",
                            current, cap));
        }
    }

    /**
     * Post-action increment. No-op when {@code costUsd} is null, zero, or
     * negative — typical for DISPATCH_TO_RUNNER actions that don't trigger
     * any LLM call.
     */
    public void recordSpend(UUID userId, BigDecimal costUsd) {
        if (userId == null || costUsd == null) return;
        if (costUsd.signum() <= 0) return;
        String key = keyFor(userId);
        try {
            // INCRBYFLOAT returns the new value as a String; we don't need
            // it but Redis's command produces it. Round to 6 dp via the
            // input itself so the key never accumulates float drift.
            BigDecimal increment = costUsd.setScale(6, RoundingMode.HALF_UP);
            redis.opsForValue().increment(key, increment.doubleValue());
            // expire fires only on first write; safe to set every time.
            redis.expire(key, KEY_TTL);
        } catch (Exception e) {
            // Cost cap is advisory — if Redis is down we don't want to
            // fail the user_action over telemetry. Log and continue.
            log.warn("cost_cap.record_failed userId={} cost={} reason={}",
                    userId, costUsd, e.getMessage());
        }
    }

    /** Today's running spend for the user, in USD. 0.0 when no key yet. */
    public double currentSpend(UUID userId) {
        if (userId == null) return 0.0;
        return readSpend(keyFor(userId));
    }

    // -----------------------------------------------------------------

    private double readSpend(String key) {
        try {
            String raw = redis.opsForValue().get(key);
            if (raw == null || raw.isBlank()) return 0.0;
            return Double.parseDouble(raw);
        } catch (NumberFormatException nfe) {
            log.warn("cost_cap.parse_failed key={}", key);
            return 0.0;
        } catch (Exception e) {
            log.warn("cost_cap.read_failed key={} reason={}", key, e.getMessage());
            return 0.0;
        }
    }

    private static String keyFor(UUID userId) {
        // UTC date key so cap resets at the same instant for all users
        // regardless of timezone — simpler to reason about than per-user
        // local midnight.
        return KEY_PREFIX + userId + ":" + LocalDate.now(ZoneOffset.UTC);
    }
}
