package com.fpt.nova.common.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fpt.nova.common.exception.ApiError;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;

import com.fpt.nova.common.config.NovaProperties;

@Configuration
@RequiredArgsConstructor
@EnableMethodSecurity
@EnableConfigurationProperties(NovaProperties.class)
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtFilter;
    private final InternalSecretFilter internalSecretFilter;
    private final TenantContextFilter tenantContextFilter;
    private final ObjectMapper mapper;

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
            .csrf(AbstractHttpConfigurer::disable)
            .cors(cors -> cors.configurationSource(corsSource()))
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(auth -> auth
                // Public
                .requestMatchers(
                        "/api/auth/login",
                        "/api/auth/logout",
                        "/actuator/health",
                        "/actuator/info",
                        "/api/v3/api-docs/**",
                        "/api/swagger-ui.html",
                        "/api/swagger-ui/**"
                ).permitAll()
                // Internal service-to-service (ai-agents -> backend). No JWT
                // because ai-agents has no user token. Phase 2 hardening:
                // InternalSecretFilter enforces X-Internal-Secret header
                // when nova.internal.secret is set; otherwise permits
                // (legacy local-dev behavior).
                .requestMatchers("/api/internal/**").permitAll()
                // P2-S6.5 — admin user CRUD restricted to PLATFORM_ADMIN
                // (cross-tenant). Method-level @PreAuthorize on
                // AdminUserController is the source of truth; this
                // matcher is belt-and-braces in case an endpoint is
                // added without the annotation.
                .requestMatchers("/api/admin/**").hasRole("PLATFORM_ADMIN")
                .anyRequest().authenticated()
            )
            .exceptionHandling(eh -> eh
                .authenticationEntryPoint((req, res, ex) -> writeError(res, 401, "unauthenticated",
                        "Authentication required"))
                .accessDeniedHandler((req, res, ex) -> writeError(res, 403, "forbidden",
                        "Insufficient role"))
            )
            .addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class)
            // Runs after JWT so /api/internal/** (which JWT permits) still
            // gets gated on the shared secret header.
            .addFilterAfter(internalSecretFilter, JwtAuthenticationFilter.class)
            // P2-S5 — runs after JWT/internal so the principal is populated
            // before we SET LOCAL app.tenant_id. Gated by
            // nova.tenancy.rls-enabled — a no-op until policies are enabled.
            .addFilterAfter(tenantContextFilter, InternalSecretFilter.class);

        return http.build();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration cfg) throws Exception {
        return cfg.getAuthenticationManager();
    }

    private CorsConfigurationSource corsSource() {
        var cfg = new CorsConfiguration();
        cfg.setAllowedOriginPatterns(List.of(
                "http://localhost:3000",
                "http://127.0.0.1:3000",
                "http://localhost:5173"
        ));
        cfg.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        cfg.setAllowedHeaders(List.of("*"));
        cfg.setAllowCredentials(true);
        cfg.setMaxAge(3600L);

        var src = new UrlBasedCorsConfigurationSource();
        src.registerCorsConfiguration("/api/**", cfg);
        return src;
    }

    private void writeError(HttpServletResponse res, int status, String code, String message) throws java.io.IOException {
        res.setStatus(status);
        res.setContentType("application/json");
        mapper.writeValue(res.getWriter(), new ApiError(code, message, null));
    }
}
