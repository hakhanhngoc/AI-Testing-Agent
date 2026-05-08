-- =============================================================================
-- NOVA baseline schema — v1
-- Covers: users, scenarios, test cases, steps, playwright, executions,
--         results, code fix suggestions, pipeline runs, token tracking,
--         audit logs, source uploads, llm cache, pgvector embeddings.
-- =============================================================================

CREATE EXTENSION IF NOT EXISTS "pgcrypto";
CREATE EXTENSION IF NOT EXISTS "vector";

-- -----------------------------------------------------------------------------
-- Users
-- -----------------------------------------------------------------------------
CREATE TABLE users (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    email           VARCHAR(255) NOT NULL UNIQUE,
    password_hash   VARCHAR(255) NOT NULL,
    display_name    VARCHAR(100) NOT NULL,
    role            VARCHAR(30)  NOT NULL CHECK (role IN ('QA_ENGINEER', 'QA_LEAD', 'DEVELOPER', 'PM_BA', 'ADMIN')),
    is_active       BOOLEAN      NOT NULL DEFAULT TRUE,
    last_login_at   TIMESTAMPTZ,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_users_email ON users(email);

-- -----------------------------------------------------------------------------
-- Source uploads (US-7.3 ZIP upload)
-- -----------------------------------------------------------------------------
CREATE TABLE source_code_uploads (
    id                UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    filename          VARCHAR(255) NOT NULL,
    file_size_bytes   BIGINT       NOT NULL,
    file_count        INTEGER,
    source_root_path  VARCHAR(500) NOT NULL,
    extracted_path    VARCHAR(500) NOT NULL,
    object_storage_key VARCHAR(500),
    uploaded_by       UUID NOT NULL REFERENCES users(id),
    uploaded_at       TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_source_uploads_uploaded_by ON source_code_uploads(uploaded_by, uploaded_at DESC);

-- -----------------------------------------------------------------------------
-- Test Scenarios (F1, EPIC 1)
-- -----------------------------------------------------------------------------
CREATE TABLE test_scenarios (
    id                UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    title             VARCHAR(500) NOT NULL,
    title_hash        CHAR(64)     NOT NULL,            -- SHA-256 of normalized title for dedup
    description       TEXT,
    module            VARCHAR(200),
    type              VARCHAR(30)  NOT NULL CHECK (type IN ('HAPPY_PATH', 'EDGE_CASE', 'NEGATIVE', 'BOUNDARY')),
    priority          VARCHAR(10)  NOT NULL CHECK (priority IN ('P0', 'P1', 'P2', 'P3')),
    priority_source   VARCHAR(10)  NOT NULL DEFAULT 'AI' CHECK (priority_source IN ('AI', 'USER')),
    priority_signals  JSONB,
    confidence        VARCHAR(10)  CHECK (confidence IN ('HIGH', 'MEDIUM', 'LOW')),
    confidence_reason TEXT,
    status            VARCHAR(20)  NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT', 'IN_REVIEW', 'APPROVED', 'ARCHIVED')),
    source_file_path  VARCHAR(500),
    source_function   VARCHAR(200),
    generated_by      VARCHAR(10)  NOT NULL CHECK (generated_by IN ('AI', 'MANUAL')),
    parent_scenario_id UUID REFERENCES test_scenarios(id),
    version           INTEGER      NOT NULL DEFAULT 1,
    pipeline_run_id   UUID,
    created_by        UUID NOT NULL REFERENCES users(id),
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at        TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_scenarios_status        ON test_scenarios(status);
CREATE INDEX idx_scenarios_module        ON test_scenarios(module);
CREATE INDEX idx_scenarios_dedup         ON test_scenarios(source_file_path, title_hash);
CREATE INDEX idx_scenarios_pipeline_run  ON test_scenarios(pipeline_run_id);

-- -----------------------------------------------------------------------------
-- Test Cases (F2, EPIC 2)
-- -----------------------------------------------------------------------------
CREATE TABLE test_cases (
    id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    scenario_id      UUID NOT NULL REFERENCES test_scenarios(id) ON DELETE CASCADE,
    title            VARCHAR(500) NOT NULL,
    precondition     TEXT,
    priority         VARCHAR(10)  NOT NULL CHECK (priority IN ('CRITICAL', 'HIGH', 'MEDIUM', 'LOW')),
    status           VARCHAR(20)  NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT', 'READY', 'EXECUTED', 'PASSED', 'FAILED')),
    generated_by     VARCHAR(10)  NOT NULL CHECK (generated_by IN ('AI', 'MANUAL')),
    version          INTEGER      NOT NULL DEFAULT 1,
    created_by       UUID NOT NULL REFERENCES users(id),
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at       TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_testcases_scenario ON test_cases(scenario_id);
CREATE INDEX idx_testcases_status   ON test_cases(status);

CREATE TABLE test_steps (
    id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    test_case_id     UUID NOT NULL REFERENCES test_cases(id) ON DELETE CASCADE,
    step_order       INTEGER      NOT NULL,
    action           TEXT         NOT NULL,
    input_data       TEXT,
    expected_result  TEXT,
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    UNIQUE (test_case_id, step_order)
);
CREATE INDEX idx_teststeps_case ON test_steps(test_case_id, step_order);

-- -----------------------------------------------------------------------------
-- Playwright Tests (F3, EPIC 4)
-- -----------------------------------------------------------------------------
CREATE TABLE playwright_tests (
    id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    test_case_id     UUID NOT NULL REFERENCES test_cases(id) ON DELETE CASCADE,
    schema_version   VARCHAR(10) NOT NULL DEFAULT '0.1',
    json_content     JSONB       NOT NULL,
    script_content   TEXT,
    status           VARCHAR(20) NOT NULL DEFAULT 'GENERATED' CHECK (status IN ('GENERATED', 'VALIDATED', 'EXECUTABLE')),
    version          INTEGER     NOT NULL DEFAULT 1,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at       TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_playwright_testcase ON playwright_tests(test_case_id);

CREATE TABLE test_executions (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    playwright_test_id  UUID NOT NULL REFERENCES playwright_tests(id) ON DELETE CASCADE,
    status              VARCHAR(20) NOT NULL CHECK (status IN ('QUEUED', 'RUNNING', 'PASSED', 'FAILED', 'ERROR')),
    run_mode            VARCHAR(10) NOT NULL DEFAULT 'silent' CHECK (run_mode IN ('silent', 'recorded')),
    browser_type        VARCHAR(20),
    viewport_w          INTEGER,
    viewport_h          INTEGER,
    started_at          TIMESTAMPTZ,
    completed_at        TIMESTAMPTZ,
    duration_ms         BIGINT,
    logs_url            VARCHAR(500),
    trace_url           VARCHAR(500),
    video_url           VARCHAR(500),
    dispatched_by       UUID REFERENCES users(id),
    pipeline_run_id     UUID,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_executions_playwright ON test_executions(playwright_test_id, created_at DESC);
CREATE INDEX idx_executions_status     ON test_executions(status, created_at DESC);

CREATE TABLE test_results (
    id                UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    execution_id      UUID NOT NULL REFERENCES test_executions(id) ON DELETE CASCADE,
    test_case_id      UUID NOT NULL REFERENCES test_cases(id),
    status            VARCHAR(20) NOT NULL CHECK (status IN ('PASSED', 'FAILED', 'SKIPPED', 'ERROR')),
    failed_step_order INTEGER,
    error_message     TEXT,
    screenshot_url    VARCHAR(500),
    review_status     VARCHAR(20) DEFAULT 'PENDING' CHECK (review_status IN ('PENDING', 'REVIEWED', 'APPROVED', 'REJECTED')),
    reviewer_id       UUID REFERENCES users(id),
    review_comment    TEXT,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_results_execution ON test_results(execution_id);
CREATE INDEX idx_results_status    ON test_results(status, created_at DESC);

-- -----------------------------------------------------------------------------
-- Code Fix Suggestions (A4 output, EPIC 6)
-- -----------------------------------------------------------------------------
CREATE TABLE code_fix_suggestions (
    id                UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    test_result_id    UUID NOT NULL REFERENCES test_results(id) ON DELETE CASCADE,
    source_file_path  VARCHAR(500) NOT NULL,
    line_range_start  INTEGER,
    line_range_end    INTEGER,
    failure_category  VARCHAR(30) CHECK (failure_category IN ('ASSERTION', 'RUNTIME', 'TIMEOUT', 'SELECTOR_NOT_FOUND', 'OTHER')),
    original_code     TEXT NOT NULL,
    suggested_code    TEXT NOT NULL,
    explanation       TEXT,
    patch_content     TEXT,
    status            VARCHAR(20) NOT NULL DEFAULT 'SUGGESTED' CHECK (status IN ('SUGGESTED', 'ACCEPTED', 'REJECTED')),
    rejected_reason   TEXT,
    decided_by        UUID REFERENCES users(id),
    decided_at        TIMESTAMPTZ,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_fix_suggestions_result ON code_fix_suggestions(test_result_id, created_at DESC);

-- -----------------------------------------------------------------------------
-- Pipeline runs (US-4.12)
-- -----------------------------------------------------------------------------
CREATE TABLE pipeline_runs (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_action_id      UUID,                                    -- FK added later after user_actions exists
    triggered_by        UUID NOT NULL REFERENCES users(id),
    source_upload_id    UUID REFERENCES source_code_uploads(id),
    target_branch       VARCHAR(200),
    run_mode            VARCHAR(10) NOT NULL DEFAULT 'silent' CHECK (run_mode IN ('silent', 'recorded')),
    current_stage       VARCHAR(30),
    status              VARCHAR(20) NOT NULL DEFAULT 'QUEUED' CHECK (status IN ('QUEUED', 'RUNNING', 'COMPLETED', 'FAILED', 'CANCELLED')),
    started_at          TIMESTAMPTZ,
    completed_at        TIMESTAMPTZ,
    duration_ms         BIGINT,
    artifacts_summary   JSONB,
    error_stage         VARCHAR(30),
    error_message       TEXT,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_pipeline_runs_user    ON pipeline_runs(triggered_by, created_at DESC);
CREATE INDEX idx_pipeline_runs_status  ON pipeline_runs(status, created_at DESC);

CREATE TABLE pipeline_stage_logs (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    pipeline_run_id UUID NOT NULL REFERENCES pipeline_runs(id) ON DELETE CASCADE,
    stage           VARCHAR(30) NOT NULL,
    status          VARCHAR(20) NOT NULL CHECK (status IN ('QUEUED', 'RUNNING', 'COMPLETED', 'FAILED', 'SKIPPED')),
    started_at      TIMESTAMPTZ,
    finished_at     TIMESTAMPTZ,
    artifact_count  INTEGER DEFAULT 0,
    error_detail    TEXT,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_pipeline_logs_run ON pipeline_stage_logs(pipeline_run_id, stage);

-- -----------------------------------------------------------------------------
-- User Actions (token tracking hierarchy root — §9.3)
-- -----------------------------------------------------------------------------
CREATE TABLE user_actions (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id         UUID NOT NULL REFERENCES users(id),
    action_type     VARCHAR(50) NOT NULL CHECK (action_type IN (
        'SCENARIO_GENERATE',
        'TESTCASE_GENERATE',
        'PLAYWRIGHT_GENERATE',
        'PIPELINE_RUN_FULL',
        'FIX_SUGGESTION_RETRY',
        'FIX_SUGGESTION_AUTO',
        'DISPATCH_TO_RUNNER'
    )),
    entity_type     VARCHAR(50),
    entity_id       UUID,
    pipeline_run_id UUID REFERENCES pipeline_runs(id),
    status          VARCHAR(20) NOT NULL DEFAULT 'RUNNING' CHECK (status IN ('RUNNING', 'COMPLETED', 'FAILED', 'CANCELLED')),
    started_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    finished_at     TIMESTAMPTZ,
    duration_ms     BIGINT,
    tokens_input    BIGINT      NOT NULL DEFAULT 0,
    tokens_output   BIGINT      NOT NULL DEFAULT 0,
    tokens_cached   BIGINT      NOT NULL DEFAULT 0,
    cost_usd        NUMERIC(10,6) NOT NULL DEFAULT 0,
    cost_saved_usd  NUMERIC(10,6) NOT NULL DEFAULT 0,
    error_message   TEXT,
    client_ip       INET,
    user_agent      TEXT,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_user_actions_user_started ON user_actions(user_id, started_at DESC);
CREATE INDEX idx_user_actions_type_started ON user_actions(action_type, started_at DESC);
CREATE INDEX idx_user_actions_pipeline     ON user_actions(pipeline_run_id);

-- Now add back-reference from pipeline_runs to user_actions
ALTER TABLE pipeline_runs
    ADD CONSTRAINT fk_pipeline_runs_user_action
    FOREIGN KEY (user_action_id) REFERENCES user_actions(id);

-- -----------------------------------------------------------------------------
-- LLM Audit (per LLM call — FK to user_actions)
-- -----------------------------------------------------------------------------
CREATE TABLE llm_audit (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_action_id  UUID NOT NULL REFERENCES user_actions(id) ON DELETE CASCADE,
    pipeline_run_id UUID REFERENCES pipeline_runs(id),
    stage_name      VARCHAR(30),                     -- A1 / A2 / A2_TESTCASE / A3 / A4
    agent_name      VARCHAR(30),
    provider        VARCHAR(30),                     -- anthropic / vertex / openai
    model           VARCHAR(100),
    prompt_version  VARCHAR(20),
    input_tokens    BIGINT NOT NULL,
    output_tokens   BIGINT NOT NULL,
    cached_hit      BOOLEAN NOT NULL DEFAULT FALSE,
    cached_tokens   BIGINT,
    cost_usd        NUMERIC(10,6) NOT NULL DEFAULT 0,
    duration_ms     BIGINT,
    error_code      VARCHAR(50),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_llm_audit_user_action ON llm_audit(user_action_id);
CREATE INDEX idx_llm_audit_created     ON llm_audit(created_at DESC);
CREATE INDEX idx_llm_audit_model       ON llm_audit(model, created_at DESC);

-- -----------------------------------------------------------------------------
-- LLM Cache (cold store — Redis is hot)
-- -----------------------------------------------------------------------------
CREATE TABLE llm_cache (
    cache_key        CHAR(64) PRIMARY KEY,                 -- SHA-256
    agent_name       VARCHAR(30),
    prompt_version   VARCHAR(20),
    model            VARCHAR(100),
    response_content JSONB       NOT NULL,
    input_tokens     BIGINT,
    output_tokens    BIGINT,
    ttl_expires_at   TIMESTAMPTZ NOT NULL,
    hit_count        BIGINT      NOT NULL DEFAULT 0,
    last_hit_at      TIMESTAMPTZ,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_llm_cache_ttl ON llm_cache(ttl_expires_at);

-- -----------------------------------------------------------------------------
-- Daily usage summary (materialized view — refreshed by @Scheduled job)
-- -----------------------------------------------------------------------------
CREATE MATERIALIZED VIEW daily_usage_summary AS
SELECT
    user_id,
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
GROUP BY user_id, DATE(started_at AT TIME ZONE 'UTC'), action_type;

CREATE UNIQUE INDEX idx_daily_usage_unique
    ON daily_usage_summary(user_id, usage_date, action_type);

-- -----------------------------------------------------------------------------
-- Audit Logs (US-8.4)
-- -----------------------------------------------------------------------------
CREATE TABLE audit_logs (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id       UUID REFERENCES users(id),
    action        VARCHAR(100) NOT NULL,        -- GENERATE / APPROVE / EXECUTE / CONFIGURE / AUTH / ADMIN
    entity_type   VARCHAR(50),
    entity_id     UUID,
    before_value  JSONB,
    after_value   JSONB,
    client_ip     INET,
    user_agent    TEXT,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_audit_logs_user    ON audit_logs(user_id, created_at DESC);
CREATE INDEX idx_audit_logs_entity  ON audit_logs(entity_type, entity_id);
CREATE INDEX idx_audit_logs_action  ON audit_logs(action, created_at DESC);

-- -----------------------------------------------------------------------------
-- Code Embeddings (pgvector — A1 RAG, optional)
-- -----------------------------------------------------------------------------
CREATE TABLE code_embeddings (
    id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    upload_id      UUID NOT NULL REFERENCES source_code_uploads(id) ON DELETE CASCADE,
    file_path      VARCHAR(500) NOT NULL,
    function_name  VARCHAR(200),
    summary        TEXT,
    embedding      vector(1536),
    created_at     TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_code_embeddings_upload ON code_embeddings(upload_id);
-- HNSW index for ANN search (pgvector 0.5+)
CREATE INDEX idx_code_embeddings_vector ON code_embeddings USING hnsw (embedding vector_cosine_ops);

-- -----------------------------------------------------------------------------
-- Platform settings (EPIC 7)
-- -----------------------------------------------------------------------------
CREATE TABLE platform_settings (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    key           VARCHAR(100) NOT NULL UNIQUE,
    value         JSONB        NOT NULL,
    description   TEXT,
    updated_by    UUID REFERENCES users(id),
    updated_at    TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

-- Seed default rows will come in V2.
