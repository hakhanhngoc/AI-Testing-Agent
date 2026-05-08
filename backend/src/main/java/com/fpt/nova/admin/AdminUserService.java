package com.fpt.nova.admin;

import com.fpt.nova.admin.dto.AdminUserSummary;
import com.fpt.nova.admin.dto.CreateUserRequest;
import com.fpt.nova.auth.Role;
import com.fpt.nova.auth.User;
import com.fpt.nova.auth.UserRepository;
import com.fpt.nova.common.exception.ApiException;
import com.fpt.nova.common.web.PagedResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * P2-S6.5 — admin-only user CRUD. Creating a user implicitly creates a
 * tenant (Q3.1=c, one tenant per user) by assigning a fresh UUID to
 * {@code tenant_id}. {@link Role#PLATFORM_ADMIN} accounts get the
 * sentinel {@code "system"} so they're recognizable in DB inspection
 * and never collide with a real tenant UUID.
 */
@Service
@RequiredArgsConstructor
public class AdminUserService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    @Transactional
    public AdminUserSummary create(CreateUserRequest req) {
        userRepository.findByEmailIgnoreCase(req.email()).ifPresent(existing -> {
            throw new ApiException(HttpStatus.CONFLICT, "user_email_in_use",
                    "Email already in use: " + req.email());
        });

        Role role = req.role() == null ? Role.QA_ENGINEER : req.role();
        // PLATFORM_ADMIN accounts share the 'system' sentinel; everyone
        // else gets a fresh per-user tenant UUID. This is the entire
        // tenant-provisioning flow — no separate Tenant table per Q3.2=a.
        String tenantId = role == Role.PLATFORM_ADMIN ? "system" : UUID.randomUUID().toString();

        var u = User.builder()
                .email(req.email())
                .passwordHash(passwordEncoder.encode(req.password()))
                .displayName(req.displayName())
                .role(role)
                .tenantId(tenantId)
                .active(true)
                .build();
        userRepository.save(u);
        return AdminUserSummary.from(u);
    }

    @Transactional(readOnly = true)
    public PagedResponse<AdminUserSummary> list(int page, int size) {
        var p = userRepository.findAll(PageRequest.of(page, size, Sort.by("email").ascending()));
        return PagedResponse.from(p, AdminUserSummary::from);
    }

    @Transactional
    public void deactivate(UUID id) {
        var u = userRepository.findById(id).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "user_not_found", "User not found: " + id));
        // Soft delete — preserves FK integrity for user_actions / llm_audit
        // history. A future hard-purge job can run after a retention window.
        u.setActive(false);
        userRepository.save(u);
    }
}
