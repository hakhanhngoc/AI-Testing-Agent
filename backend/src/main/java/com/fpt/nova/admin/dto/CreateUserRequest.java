package com.fpt.nova.admin.dto;

import com.fpt.nova.auth.Role;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Body for {@code POST /api/admin/users}. The created user gets a
 * fresh {@code tenant_id = UUID()} (P2-S6.5 Q3.1=c — one tenant per
 * user). Role defaults to {@code QA_ENGINEER} when omitted.
 */
public record CreateUserRequest(
        @NotBlank @Email @Size(max = 255) String email,
        @NotBlank @Size(min = 8, max = 100) String password,
        @NotBlank @Size(max = 100) String displayName,
        Role role
) {}
