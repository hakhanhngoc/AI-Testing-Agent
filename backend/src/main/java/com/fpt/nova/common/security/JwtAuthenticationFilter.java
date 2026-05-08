package com.fpt.nova.common.security;

import com.fpt.nova.auth.JwtService;
import com.fpt.nova.auth.Role;
import com.fpt.nova.common.config.NovaProperties;
import io.jsonwebtoken.Claims;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.lang.NonNull;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final String BEARER_PREFIX = "Bearer ";

    private final JwtService jwtService;
    private final NovaProperties props;

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request,
                                    @NonNull HttpServletResponse response,
                                    @NonNull FilterChain chain)
            throws ServletException, IOException {

        String token = extractToken(request);
        if (token != null) {
            try {
                Claims claims = jwtService.parseClaims(token);
                UUID userId = UUID.fromString(claims.getSubject());
                String email = claims.get("email", String.class);
                Role role = Role.valueOf(claims.get("role", String.class));
                // P2-S5: tenantId optional in the token (single-tenant deploys
                // omit it). Default to "default" so existing tokens still
                // produce a non-null principal field — RLS policies match
                // current_setting('app.tenant_id', true) which TenantContextFilter
                // populates per request.
                String tenantId = claims.get("tenantId", String.class);
                if (tenantId == null || tenantId.isBlank()) {
                    tenantId = UserPrincipal.DEFAULT_TENANT;
                }

                var principal = new UserPrincipal(userId, email, role, tenantId);
                var authorities = List.of(new SimpleGrantedAuthority("ROLE_" + role.name()));

                var auth = new UsernamePasswordAuthenticationToken(principal, null, authorities);
                auth.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));

                SecurityContextHolder.getContext().setAuthentication(auth);
            } catch (Exception e) {
                // Invalid / expired token → leave context empty; downstream returns 401.
                SecurityContextHolder.clearContext();
            }
        }

        chain.doFilter(request, response);
    }

    /**
     * Token lookup order:
     *
     * <ol>
     *   <li>HttpOnly cookie {@code nova.auth-cookie.name} — preferred path
     *       for browser callers. {@code EventSource} sends cookies
     *       automatically when {@code withCredentials: true}, so SSE
     *       endpoints work without any query-param fallback.</li>
     *   <li>{@code Authorization: Bearer ...} header — kept for non-browser
     *       callers (curl, postman, ai-agents → backend service-to-service
     *       on user-acting paths). Server-to-server internal calls use
     *       {@code X-Internal-Secret} instead and skip JWT entirely.</li>
     * </ol>
     */
    private String extractToken(HttpServletRequest request) {
        String fromCookie = readAuthCookie(request);
        if (fromCookie != null) return fromCookie;

        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith(BEARER_PREFIX)) {
            return header.substring(BEARER_PREFIX.length());
        }
        return null;
    }

    private String readAuthCookie(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) return null;
        String name = props.getAuthCookie().getName();
        for (Cookie c : cookies) {
            if (name.equals(c.getName())) {
                String value = c.getValue();
                return (value == null || value.isBlank()) ? null : value;
            }
        }
        return null;
    }
}
