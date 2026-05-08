-- =============================================================================
-- V7 — Add PLATFORM_ADMIN role (P2-S6.5)
-- =============================================================================
-- SK AX Q3.3 = (a): cross-tenant ops role for support + global cost dashboard.
-- Implementation: TenantContextFilter detects this role and sets
-- app.tenant_id = '' so the V6 policies match every row (the empty-string
-- bypass branch).
--
-- The DevSeedRunner default admin (admin@nova.local) becomes PLATFORM_ADMIN
-- with tenant_id='system' (sentinel — never matched by policy because
-- ENABLE RLS isn't on the users table). New PLATFORM_ADMIN accounts are
-- granted via the admin user CRUD that ships in this same sprint.
-- =============================================================================

ALTER TABLE users DROP CONSTRAINT IF EXISTS users_role_check;

ALTER TABLE users
    ADD CONSTRAINT users_role_check
    CHECK (role IN ('QA_ENGINEER', 'QA_LEAD', 'DEVELOPER', 'PM_BA', 'ADMIN', 'PLATFORM_ADMIN'));

-- Promote the seeded admin@nova.local (if present) from ADMIN to
-- PLATFORM_ADMIN and re-tag its tenant_id to the 'system' sentinel.
-- Idempotent — the WHERE clause means re-running this against an already
-- migrated DB is a no-op.
UPDATE users
   SET role = 'PLATFORM_ADMIN',
       tenant_id = 'system'
 WHERE LOWER(email) = 'admin@nova.local'
   AND role = 'ADMIN';
