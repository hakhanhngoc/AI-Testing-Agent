# Token Tracking per User Action

Detailed spec for the per-user-action token & cost tracking feature. See also NOVA_EXECUTION_PLAN.md §9.3.

## Goal

Every user-visible action that consumes LLM budget must be attributable: **who did what, when, how much did it cost, how much was cached, which LLM calls fired underneath.** This data drives:

1. Daily / weekly / monthly usage dashboards for users and admins
2. Per-agent cost optimization (which prompt is most expensive? where is cache hit rate lowest?)
3. Budget enforcement (hard caps per run, per user per day)
4. Client-facing cost transparency for Phase 2 commercial discussions

## Hierarchy

```
user_action
 ├── (optional) pipeline_run
 │    ├── stage A1 → llm_audit row N
 │    ├── stage A2 scenario → llm_audit row N+1
 │    ├── stage A2 testcase → llm_audit row N+2
 │    ├── stage A3 → llm_audit row N+3
 │    └── stage A4 (if FAIL) → llm_audit row N+4
 └── (direct) llm_audit rows (when action doesn't spawn a pipeline — e.g. manual A4 retry)
```

Every `llm_audit` row carries a mandatory `user_action_id`. This invariant is enforced by a NOT NULL FK constraint, not by convention.

## Tracked action types

| `action_type` | Frontend trigger | Scope |
|---|---|---|
| `SCENARIO_GENERATE` | F1 `[AI Generate]` | A1 + A2 scenario |
| `TESTCASE_GENERATE` | F2 `[Generate from Scenario]` | A2 testcase |
| `PLAYWRIGHT_GENERATE` | F3 `[AI Generate Playwright]` | A3 |
| `PIPELINE_RUN_FULL` | F3 `[Generate & Run Full Pipeline]` | A1 + A2 + A2' + A3 + (A4 if FAIL) |
| `FIX_SUGGESTION_RETRY` | F4 `[↺ Retry Analysis]` | A4 |
| `FIX_SUGGESTION_AUTO` | Auto on test FAILED | A4 |
| `DISPATCH_TO_RUNNER` | F3 `[Dispatch]` | 0 LLM (but tracked for timeline) |

## Propagation rules

1. **Backend interceptor** (`ActionTrackingInterceptor`) attached to all `/api/**/generate`, `/api/pipeline/run-full`, and `/api/results/:id/fix-suggestion` endpoints.
2. Interceptor creates a `user_actions` row BEFORE invoking the service layer. Status = `RUNNING`, `started_at = NOW()`.
3. The `user_action_id` is stored in request-scoped bean (`UserActionContext`) and propagated:
   - To the AI agent service via **HTTP header `X-User-Action-ID`**
   - To the runner service via the request body field `userActionId`
   - To pipeline_run records via FK column
4. **AI agent service** (Python): every LLM call goes through a single wrapper (`llm.invoke(...)`) that reads `X-User-Action-ID` from request context and inserts an `llm_audit` row after each call.
5. **On request completion**, a post-handler in the backend:
   - Queries `SUM(input_tokens, output_tokens, cost_usd)` from `llm_audit WHERE user_action_id = ?`
   - Updates the `user_actions` row: status = `COMPLETED`, `finished_at`, aggregated totals
   - Publishes SSE event `action.completed` to frontend so the toast can render with the final numbers

## REST API

### GET `/api/usage/me/summary`

Query params:
- `period` — `today` | `7d` | `30d` | `month` | `custom`
- `from`, `to` — ISO 8601 dates (if `period=custom`)

Response:
```json
{
  "period": { "from": "2026-05-01", "to": "2026-05-14" },
  "totals": {
    "actions": 42,
    "tokensInput": 125000,
    "tokensOutput": 48000,
    "tokensCached": 31000,
    "costUsd": 3.24,
    "costSavedUsd": 1.10,
    "cacheHitRate": 0.34
  },
  "breakdownByAction": [
    { "actionType": "PIPELINE_RUN_FULL", "count": 5, "costUsd": 2.10 },
    { "actionType": "SCENARIO_GENERATE", "count": 12, "costUsd": 0.80 }
  ],
  "breakdownByAgent": [
    { "agent": "A1", "model": "gemini-2.5-pro", "tokensIn": 40000, "tokensOut": 12000, "costUsd": 0.50 },
    { "agent": "A2", "model": "claude-sonnet-4-6", "tokensIn": 60000, "tokensOut": 28000, "costUsd": 2.20 }
  ]
}
```

### GET `/api/usage/me/actions`

Query params: `limit`, `offset`, `actionType`, `status`

Response: paginated list of `user_actions` records with primary entity references.

### GET `/api/usage/action/{id}`

Returns the action + all `llm_audit` rows underneath (drill-down).

### GET `/api/usage/me/export`

Query params: `period`, `format=csv`

Response: CSV download, one row per user_action, with token/cost columns.

### GET `/api/admin/usage/users`  *(admin only)*

Per-user aggregates for the requested period.

## Frontend widgets

### Header badge (all pages)

Shown in the main layout Header. Clickable → `/settings/usage`.

```
🪙 Today: 12,450 tok · $0.34
```

Polls `GET /api/usage/me/summary?period=today` every 60s (or via SSE push on `action.completed`).

### Completion toast

After any tracked action finishes, the frontend receives an SSE `action.completed` event with the aggregated totals and renders an Ant Design notification:

```
✓ Scenario generated successfully
  3,240 tokens · $0.12 · saved $0.08 from cache
  [ View breakdown → ]
```

### Usage page (`/settings/usage`)

- Date range picker (Today / 7d / 30d / Custom)
- 4 summary cards: Actions, Tokens, Cost, Cache savings
- Stacked bar chart: daily cost, stack by action_type
- Table of action history (paginated, sortable) — each row expandable to show its `llm_audit` rows
- `[Export CSV]` button

### Pipeline progress stepper

While a pipeline is running, each stage shows live token counts pushed via SSE:

```
[✓] A1 Code Analysis      · 8,200 tok · $0.06
[✓] A2 Scenario Gen       · 4,100 tok · $0.18
[⏳] A2 Test Case Gen      · 2,340 tok · $0.10 (running...)
[ ] A3 Playwright Gen
[ ] Execute
```

### Pre-flight modal warning

Before `[Start Generate]` or `[Run Full Pipeline]`, show estimated cost based on historical average for the same `action_type` on the same user's account:

```
ℹ️ Estimated cost: $0.80 – $1.40
   Your daily budget remaining: $16.20 / $20.00
   [Cancel]  [Proceed]
```

## Cost enforcement

- **Per-call max output tokens:** `LLM_MAX_OUTPUT_TOKENS_PER_CALL` (default 8000) — enforced at the Python wrapper
- **Per-run cap:** `LLM_MAX_COST_PER_RUN` (default $2) — mid-run, LangGraph checks cumulative cost after each node; if exceeded, pipeline halts with status `FAILED` and reason `COST_CAP_EXCEEDED`
- **Per-user daily cap:** `LLM_MAX_COST_PER_USER_PER_DAY` (default $20) — enforced in `ActionTrackingInterceptor` at action start; 403 if exceeded

## Retention

- `user_actions`: 180 days
- `llm_audit`: 90 days
- `daily_usage_summary`: indefinite (materialized view, refreshed hourly via `@Scheduled`)

## Privacy

- `llm_audit` stores **only metadata** — no prompt content, no LLM response bodies
- Prompt/response pairs kept separately in Promptfoo eval dataset (sampled, not per-request)
- Non-admin users can only see their own usage rows

## Grafana dashboards

Dashboards provisioned under `infra/grafana/dashboards/`:

- **Fleet cost overview** — total $/day, split by agent and by user
- **Cache effectiveness** — hit rate by agent, trend over time
- **P95 action duration** — per action_type, alerts if p95 > 2× weekly baseline
- **Top 10 expensive actions** — last 7d

## Open questions (resolve Sprint 1)

- Estimation model for pre-flight warnings — simple moving average of last 10 same-type actions? Or per-source-repo size heuristic?
- Should `DISPATCH_TO_RUNNER` actions be shown in Usage table if cost is always 0? (Proposal: include, but hide if user filters "Has cost".)
- Export format for SK audit — CSV only, or also JSON/Excel?
