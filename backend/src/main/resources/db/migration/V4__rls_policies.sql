-- =============================================================================
-- P2-S5 — Row-level security policies (DEFINED, NOT ENABLED)
-- =============================================================================
-- This migration creates the policies but does NOT call
-- ALTER TABLE ... ENABLE ROW LEVEL SECURITY. The single-tenant deployment
-- runs without RLS overhead; flipping multi-tenancy on is a separate ops
-- step, documented in docs/phase-2-plan.md "Multi-tenancy enablement".
--
-- To enable for a tenant-aware deployment:
--
--   ALTER TABLE test_scenarios ENABLE ROW LEVEL SECURITY;
--   ALTER TABLE test_scenarios FORCE ROW LEVEL SECURITY;
--   -- (repeat for every tenant_id table)
--
-- The Spring TenantContextFilter sets the session var via
--   SET LOCAL app.tenant_id = '<jwt.tenantId>';
-- on every request, scoped to the JDBC transaction.
--
-- The "true" fallback in current_setting(..., true) means: if the var
-- isn't set (background jobs, Flyway itself), the policy returns NULL
-- which excludes all rows — exactly what we want, since unsetting
-- tenant context should mean "see nothing".
--
-- Bypass: the postgres superuser the app connects as can BYPASSRLS if
-- it has the role attribute. Granting that to the dev role keeps Flyway
-- migrations working; revoke in production for the app role.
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
        EXECUTE format(
            'DROP POLICY IF EXISTS tenant_isolation ON %I',
            t
        );
        EXECUTE format(
            'CREATE POLICY tenant_isolation ON %I '
            'USING (tenant_id = current_setting(''app.tenant_id'', true))',
            t
        );
    END LOOP;
END $$;

-- The users table gets its own policy so a tenant can't enumerate users
-- in another tenant — except the bootstrap admin, which the auth flow
-- needs to look up by email regardless of session var. The auth path
-- explicitly bypasses RLS via SET LOCAL ROLE during login.
DROP POLICY IF EXISTS tenant_isolation ON users;
CREATE POLICY tenant_isolation ON users
    USING (tenant_id = current_setting('app.tenant_id', true));

-- platform_settings + llm_cache are global-ish — typically shared across
-- tenants. We still add a tenant column for future per-tenant overrides
-- but no policy is created here so reads stay global.
