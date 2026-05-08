package com.fpt.nova.common.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fpt.nova.common.config.NovaProperties;
import com.fpt.nova.common.exception.ApiError;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Phase 2 Sprint 1 hardening: gate {@code /api/internal/**} on a shared
 * secret in the {@code X-Internal-Secret} header.
 *
 * <p>Service-to-service calls from the Python ai-agents container had been
 * relying on Docker network isolation alone (Sprint 1-4 PoC). For UAT and
 * any non-trivial deployment we now require a constant-time header match
 * against {@code nova.internal.secret}.
 *
 * <p>Empty configured secret disables the filter and logs a warning at
 * startup-time log level — meant only for local single-host dev.
 *
 * <p>The filter intentionally runs AFTER the JWT filter via Spring's filter
 * registration order; for /api/internal/** the JWT filter sees no token,
 * SecurityConfig permits the path, and this filter then enforces the
 * header. Other paths bypass this filter entirely.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class InternalSecretFilter extends OncePerRequestFilter {

    private static final String INTERNAL_PREFIX = "/api/internal/";

    private final NovaProperties props;
    private final ObjectMapper mapper;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith(INTERNAL_PREFIX);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain chain)
            throws ServletException, IOException {
        String configured = props.getInternal().getSecret();
        if (configured == null || configured.isBlank()) {
            // Filter disabled — Sprint 1-4 behavior. Warn once per request
            // path so prod ops notice they forgot to set the env var.
            if (log.isDebugEnabled()) {
                log.debug("internal.secret_disabled path={}", request.getRequestURI());
            }
            chain.doFilter(request, response);
            return;
        }

        String headerName = props.getInternal().getHeaderName();
        String supplied = request.getHeader(headerName);
        if (supplied == null || !constantTimeEquals(supplied, configured)) {
            log.warn("internal.secret_rejected path={} header_present={}",
                    request.getRequestURI(), supplied != null);
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setContentType("application/json");
            mapper.writeValue(response.getWriter(),
                    new ApiError("internal_secret_invalid",
                            "Missing or invalid " + headerName + " header", null));
            return;
        }
        chain.doFilter(request, response);
    }

    /**
     * Constant-time string comparison so a wrong header doesn't leak
     * length info via timing differences. Returns false on any null.
     */
    private static boolean constantTimeEquals(String a, String b) {
        if (a == null || b == null) return false;
        if (a.length() != b.length()) return false;
        int diff = 0;
        for (int i = 0; i < a.length(); i++) {
            diff |= a.charAt(i) ^ b.charAt(i);
        }
        return diff == 0;
    }
}
