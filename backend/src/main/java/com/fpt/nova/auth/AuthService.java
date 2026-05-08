package com.fpt.nova.auth;

import com.fpt.nova.auth.dto.LoginRequest;
import com.fpt.nova.auth.dto.LoginResponse;
import com.fpt.nova.auth.dto.UserInfo;
import com.fpt.nova.common.config.NovaProperties;
import com.fpt.nova.common.exception.ApiException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.concurrent.TimeUnit;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository userRepository;
    private final JwtService jwtService;
    private final PasswordEncoder passwordEncoder;
    private final NovaProperties props;

    @Transactional
    public LoginResponse login(LoginRequest req) {
        var user = userRepository.findByEmailIgnoreCase(req.email())
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "invalid_credentials",
                        "Email or password is incorrect"));

        if (!user.isActive()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "account_inactive",
                    "Account is deactivated — contact an administrator");
        }

        if (!passwordEncoder.matches(req.password(), user.getPasswordHash())) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "invalid_credentials",
                    "Email or password is incorrect");
        }

        user.setLastLoginAt(OffsetDateTime.now());
        // entity is managed via @Transactional — update flushed at commit

        var token = jwtService.issueAccessToken(user);
        var expiresInSeconds = TimeUnit.MINUTES.toSeconds(props.getJwt().getAccessTtlMinutes());
        return new LoginResponse(token, expiresInSeconds, UserInfo.from(user));
    }
}
