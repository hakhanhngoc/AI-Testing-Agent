package com.fpt.nova.auth;

public enum Role {
    QA_ENGINEER,
    QA_LEAD,
    DEVELOPER,
    PM_BA,
    ADMIN,
    /**
     * Cross-tenant ops role — bypasses RLS by setting {@code app.tenant_id=''}
     * in {@link com.fpt.nova.common.security.TenantContextFilter}. Reserved
     * for FPT/SK ops support and the global cost dashboard. Granted
     * exclusively via DB seed or admin-CRUD; never self-served.
     * Added in P2-S6.5 per SK AX Q3.3=(a).
     */
    PLATFORM_ADMIN
}
