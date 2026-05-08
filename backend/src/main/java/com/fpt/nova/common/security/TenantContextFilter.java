package com.fpt.nova.common.security;

import com.fpt.nova.auth.Role;
import com.fpt.nova.common.config.NovaProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.lang.NonNull;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Propagates the authenticated principal's {@code tenantId} to the
 * Postgres session via {@code SET LOCAL app.tenant_id = ...} so the RLS
 * policies installed by V4 (defined) and V6 (enabled) can filter rows.
 *
 * <p>The filter is gated by {@code nova.tenancy.rls-enabled}. Prod
 * profile sets it true; dev/CI keeps it false because mock-mode dev
 * doesn't pay RLS overhead and Flyway runs as a privileged role anyway.
 *
 * <p>{@link Role#PLATFORM_ADMIN} bypasses RLS: the filter sets
 * {@code app.tenant_id=''}, and the V6 policies recognize the empty
 * string as "see all rows". Used for FPT/SK ops support and the
 * cross-tenant cost dashboard.
 *
 * <p>Runs after {@link JwtAuthenticationFilter} so the principal is
 * populated. Anonymous requests (login, /actuator/health) skip the
 * SET LOCAL — Postgres treats an unset session var as NULL, and the
 * V6 policies exclude all rows in that case (defense in depth).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class TenantContextFilter extends OncePerRequestFilter {

    private final JdbcTemplate jdbcTemplate;

    @SuppressWarnings("unused") // kept for future use when toggling per-route
    private final NovaProperties props;

    @Value("${nova.tenancy.rls-enabled:false}")
    private boolean rlsEnabled;

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request,
                                    @NonNull HttpServletResponse response,
                                    @NonNull FilterChain chain)
            throws ServletException, IOException {

        if (rlsEnabled) {
            String sessionVar = resolveSessionVar();
            if (sessionVar != null) {
                try {
                    // Single-quote-escape the value defensively — tenant ids
                    // come from the JWT (signed) so prompt-injection isn't
                    // a realistic concern, but SET LOCAL doesn't accept
                    // bind parameters so we still escape.
                    String safe = sessionVar.replace("'", "''");
                    jdbcTemplate.execute("SET LOCAL app.tenant_id = '" + safe + "'");
                } catch (Exception e) {
                    log.warn("tenant_context.set_failed value={} error={}", sessionVar, e.getMessage());
                }
            }
        }

        chain.doFilter(request, response);
    }

    /**
     * Returns the value to write into {@code app.tenant_id}:
     * <ul>
     *   <li>{@code null} — no authenticated principal; leave the var
     *       unset so the V6 policy excludes every row.</li>
     *   <li>{@code ""} — principal has {@link Role#PLATFORM_ADMIN};
     *       the empty-string branch in the V6 policy matches every
     *       row (cross-tenant view).</li>
     *   <li>tenant uuid — normal per-request scoping.</li>
     * </ul>
     */
    private String resolveSessionVar() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()) return null;
        Object principal = auth.getPrincipal();
        if (principal instanceof UserPrincipal up) {
            return up.role() == Role.PLATFORM_ADMIN ? "" : up.tenantId();
        }
        return null;
    }
}
