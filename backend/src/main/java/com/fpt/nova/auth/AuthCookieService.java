package com.fpt.nova.auth;

import com.fpt.nova.common.config.NovaProperties;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Service;

import java.time.Duration;

/**
 * P2-S5 — emits the access JWT as an HttpOnly cookie alongside the legacy
 * response body. {@code SameSite=Lax} prevents the cookie from riding
 * cross-origin POSTs while keeping top-level navigations working.
 *
 * <p>Browsers won't accept {@code Secure} cookies on plain-HTTP origins, so
 * the {@code secure} flag tracks {@code nova.auth-cookie.secure} (default
 * false for local dev; flip true behind TLS-terminating ingress).
 */
@Service
@RequiredArgsConstructor
public class AuthCookieService {

    private final NovaProperties props;

    public void writeAccessTokenCookie(HttpServletResponse response, String token) {
        var cookieProps = props.getAuthCookie();
        var cookie = ResponseCookie.from(cookieProps.getName(), token)
                .httpOnly(true)
                .secure(cookieProps.isSecure())
                .sameSite(cookieProps.getSameSite())
                .path(cookieProps.getPath())
                .maxAge(Duration.ofMinutes(props.getJwt().getAccessTtlMinutes()))
                .build();
        response.addHeader("Set-Cookie", cookie.toString());
    }

    public void clearAccessTokenCookie(HttpServletResponse response) {
        var cookieProps = props.getAuthCookie();
        var cookie = ResponseCookie.from(cookieProps.getName(), "")
                .httpOnly(true)
                .secure(cookieProps.isSecure())
                .sameSite(cookieProps.getSameSite())
                .path(cookieProps.getPath())
                .maxAge(Duration.ZERO)
                .build();
        response.addHeader("Set-Cookie", cookie.toString());
    }
}
