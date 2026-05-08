package com.fpt.nova.admin.dto;

import com.fpt.nova.auth.Role;
import com.fpt.nova.auth.User;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Row returned by the admin user CRUD endpoints. Includes
 * {@code tenantId} so a {@code PLATFORM_ADMIN} can verify the
 * isolation boundary in the Q3.4 UAT smoke test.
 */
public record AdminUserSummary(
        UUID id,
        String email,
        String displayName,
        Role role,
        String tenantId,
        boolean active,
        OffsetDateTime createdAt,
        OffsetDateTime lastLoginAt
) {
    public static AdminUserSummary from(User u) {
        return new AdminUserSummary(
                u.getId(),
                u.getEmail(),
                u.getDisplayName(),
                u.getRole(),
                u.getTenantId(),
                u.isActive(),
                u.getCreatedAt(),
                u.getLastLoginAt()
        );
    }
}
