-- =============================================================================
-- V6 — Enable Row-Level Security (P2-S6.5)
-- =============================================================================
-- SK AX confirmed Q3=yes on 2026-04-28: multi-tenancy is required for PoC.
-- Q3.1=(c): one tenant per user. Q3.3=(a): PLATFORM_ADMIN bypasses RLS.
--
-- This migration:
--   1. DROPs the V4 policies (which had no PLATFORM_ADMIN bypass clause).
--   2. RECREATEs them with the bypass: an empty-string session var means
--      "act as PLATFORM_ADMIN, see all rows". Set by TenantContextFilter
--      when the principal carries the PLATFORM_ADMIN role.
--   3. ENABLEs + FORCEs RLS on every tenant-aware business table.
--
-- The `users` table is intentionally left WITHOUT a policy and WITHOUT
-- ENABLE RLS — the auth flow must look up users by email before any
-- tenant context is known, and PLATFORM_ADMIN's admin-user-CRUD also
-- needs cross-tenant visibility. Tenant filtering for non-admin users
-- listing other users in the same tenant happens in the service layer
-- (UserAdminService), not via RLS.
--
-- platform_settings + llm_cache stay global (same as V4 — no policy,
-- no RLS).
--
-- NEW POLICY EXPRESSION:
--   tenant_id = current_setting('app.tenant_id', true)
--     OR current_setting('app.tenant_id', true) = ''
--
-- - session var = 'some-uuid'  → matches rows where tenant_id = that UUID
-- - session var = ''           → matches every row (PLATFORM_ADMIN bypass)
-- - session var unset / NULL   → matches no row (defense-in-depth for
--                                background jobs that forgot to set it)
--
-- The session var is reset to '' on connection return-to-pool by the
-- existing TenantContextFilter so a recycled connection can't leak the
-- previous request's tenant.
--
-- Reverting: see infra/helm/nova/README.md "Roll back RLS".
-- =============================================================================

DO $$
DECLARE
    t TEXT;
    tenant_tables TEXT[] := ARRAY[
        'source_code_uploads',
        'test_scenarios',
        'test_cases',
        'test_steps',
        'playwright_tests',
        'test_executions',
        'test_results',
        'code_fix_suggestions',
        'pipeline_runs',
        'pipeline_stage_logs',
        'user_actions',
        'llm_audit',
        'audit_logs',
        'code_embeddings'
    ];
BEGIN
    FOREACH t IN ARRAY tenant_tables LOOP
        -- Drop V4 policy (no bypass) and recreate with PLATFORM_ADMIN bypass.
        EXECUTE format('DROP POLICY IF EXISTS tenant_isolation ON %I', t);
        EXECUTE format(
            'CREATE POLICY tenant_isolation ON %I '
            'USING ('
            '  tenant_id = current_setting(''app.tenant_id'', true) '
            '  OR current_setting(''app.tenant_id'', true) = '''''
            ')',
            t
        );
        -- Activate. FORCE ensures even the table-owner role gets filtered
        -- (so DBA console queries also obey RLS unless they explicitly
        -- BYPASSRLS via role attribute).
        EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', t);
        EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY', t);
    END LOOP;
END $$;

-- Users table: drop V4 policy. Auth flow needs free access by email
-- before tenant context exists, and PLATFORM_ADMIN admin-user-CRUD needs
-- cross-tenant visibility. Service-layer enforcement handles the rare
-- tenant-scoped user queries.
DROP POLICY IF EXISTS tenant_isolation ON users;
