-- =============================================================================
-- P2-S5 — Multi-tenant scaffolding (column only, RLS in V4)
-- =============================================================================
-- Adds a tenant_id column to every business table. Default 'default' so the
-- existing single-tenant deployment is unaffected — every row is implicitly
-- in the "default" tenant until a multi-tenant rollout flips RLS on.
--
-- The column is intentionally NOT FK to a tenants table yet — single-tenant
-- deployments don't need the table. Phase 3 introduces a proper tenants
-- catalog when multi-tenancy is actually adopted.
--
-- Per CLAUDE.md: this migration is gated on client confirmation that
-- multi-tenancy is in scope (open question #3 in phase-2-plan.md). Adding
-- the column is safe regardless — it's a no-op until V4's policies are
-- enabled.
-- =============================================================================

-- Column definition shared by every table.
-- Length 50 fits both UUID-style and slug-style tenant identifiers.
DO $$
DECLARE
    t TEXT;
    tenant_tables TEXT[] := ARRAY[
        'users',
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
        'code_embeddings',
        'platform_settings',
        'llm_cache'
    ];
BEGIN
    FOREACH t IN ARRAY tenant_tables LOOP
        EXECUTE format(
            'ALTER TABLE %I ADD COLUMN IF NOT EXISTS tenant_id VARCHAR(50) NOT NULL DEFAULT ''default''',
            t
        );
        EXECUTE format(
            'CREATE INDEX IF NOT EXISTS idx_%I_tenant ON %I(tenant_id)',
            t, t
        );
    END LOOP;
END $$;

-- Materialized view rebuild — daily_usage_summary aggregates user_actions, so
-- it should also surface tenant_id for per-tenant cost dashboards. Drop and
-- recreate (the index is small and refreshes are cheap).
DROP MATERIALIZED VIEW IF EXISTS daily_usage_summary CASCADE;
CREATE MATERIALIZED VIEW daily_usage_summary AS
SELECT
    user_id,
    tenant_id,
    DATE(started_at AT TIME ZONE 'UTC') AS usage_date,
    action_type,
    COUNT(*)                       AS action_count,
    COALESCE(SUM(tokens_input), 0) AS total_tokens_input,
    COALESCE(SUM(tokens_output), 0) AS total_tokens_output,
    COALESCE(SUM(tokens_cached), 0) AS total_tokens_cached,
    COALESCE(SUM(cost_usd), 0)     AS total_cost_usd,
    COALESCE(SUM(cost_saved_usd), 0) AS total_cost_saved_usd,
    COALESCE(SUM(duration_ms), 0)  AS total_duration_ms
FROM user_actions
WHERE status = 'COMPLETED'
GROUP BY user_id, tenant_id, DATE(started_at AT TIME ZONE 'UTC'), action_type;

CREATE UNIQUE INDEX idx_daily_usage_unique
    ON daily_usage_summary(user_id, tenant_id, usage_date, action_type);
