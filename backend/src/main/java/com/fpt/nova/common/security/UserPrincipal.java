package com.fpt.nova.common.security;

import com.fpt.nova.auth.Role;

import java.util.UUID;

/**
 * Principal carried in Spring Security's Authentication.getPrincipal().
 *
 * <p>{@code tenantId} (P2-S5) — non-null. Single-tenant deployments resolve
 * to {@code "default"} from the User entity's {@code tenant_id} column;
 * multi-tenant deployments resolve to the JWT {@code tenantId} claim.
 */
public record UserPrincipal(UUID userId, String email, Role role, String tenantId) {

    /** Convenience for code paths that don't yet know about tenants. */
    public static final String DEFAULT_TENANT = "default";
}
