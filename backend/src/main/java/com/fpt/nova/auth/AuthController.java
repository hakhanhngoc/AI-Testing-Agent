package com.fpt.nova.auth;

import com.fpt.nova.auth.dto.LoginRequest;
import com.fpt.nova.auth.dto.LoginResponse;
import com.fpt.nova.auth.dto.UserInfo;
import com.fpt.nova.common.exception.ApiException;
import com.fpt.nova.common.security.UserPrincipal;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final UserRepository userRepository;
    private final AuthCookieService cookieService;

    @PostMapping("/login")
    public LoginResponse login(@Valid @RequestBody LoginRequest req, HttpServletResponse response) {
        LoginResponse loginResp = authService.login(req);
        // P2-S5: also drop the JWT into an HttpOnly cookie. The legacy
        // response body is preserved so existing FE bundles and CLI
        // callers keep working — the FE just stops attaching the
        // Authorization header on subsequent requests.
        cookieService.writeAccessTokenCookie(response, loginResp.accessToken());
        return loginResp;
    }

    @PostMapping("/logout")
    public Map<String, String> logout(HttpServletResponse response) {
        // Pure cookie-clear endpoint. JWTs are stateless so there's nothing
        // server-side to invalidate beyond evicting the browser cookie;
        // tokens already in flight expire naturally at access-ttl-minutes.
        cookieService.clearAccessTokenCookie(response);
        return Map.of("status", "logged_out");
    }

    @GetMapping("/me")
    public UserInfo me(@AuthenticationPrincipal UserPrincipal principal) {
        if (principal == null) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "unauthenticated", "Not authenticated");
        }
        var user = userRepository.findById(principal.userId())
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "unauthenticated", "User no longer exists"));
        return UserInfo.from(user);
    }
}
