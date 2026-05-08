# NOVA Architecture — Overview

Cross-service architecture summary for developers joining Sprint 1+. Detailed rationale and sprint plan live in [NOVA_EXECUTION_PLAN.md](../NOVA_EXECUTION_PLAN.md).

## Services

| Service | Port | Language | Role |
|---|---|---|---|
| `backend` | 8080 | Java 17 / Spring Boot 3.3 | REST API, auth (JWT), orchestration, token tracking aggregation, SSE |
| `ai-agents` | 8000 | Python 3.12 / FastAPI + LangGraph | A1-A4 agents, full-pipeline orchestrator |
| `runner` | 3100 | Node.js 20 / Playwright 1.50 | JSON payload → `.spec.ts` → execute, artifacts to MinIO |
| `frontend` | 3000 | Vite 5 / React 18 / Ant Design 5 | F1-F4 modules, Monaco editor, diff viewer, token widget |
| `postgres` | 5432 | PostgreSQL 16 + pgvector | Primary datastore + job queue (`SKIP LOCKED`) |
| `redis` | 6379 | Redis 7 | LLM response cache + runner pub/sub |
| `minio` | 9000 / 9001 | MinIO | S3-compatible artifact storage |
| `grafana` / `loki` / `tempo` | 3001 / — / 3200 | Grafana stack | Metrics, logs, distributed traces |

## End-to-end request flow (Run Full Pipeline — US-4.12)

```
┌──────────────┐
│  Frontend    │  User clicks [Generate & Run Full Pipeline]
│  (React)     │  Opens pre-flight modal, submits { sourceUploadId, targetBranch, runMode }
└───────┬──────┘
        │  POST /api/pipeline/run-full
        ▼
┌──────────────────────────────────────────────────────────────┐
│  Backend (Spring Boot)                                        │
│                                                               │
│  1. ActionTrackingInterceptor:                                │
│     - creates user_actions row (type=PIPELINE_RUN_FULL)       │
│     - user_action_id placed in request context                │
│     - check per-user daily cap → 403 if exceeded              │
│                                                               │
│  2. PipelineService:                                          │
│     - creates pipeline_runs row (status=QUEUED)                │
│     - opens SSE /api/events/{runId} for frontend              │
│     - POST http://ai-agents:8000/pipeline/run-full            │
│       Header: X-User-Action-ID: <uuid>                        │
│                                                               │
│  3. Returns { runId } → frontend subscribes to SSE            │
└───────────────────────────────┬───────────────────────────────┘
                                │
                                ▼
┌──────────────────────────────────────────────────────────────┐
│  AI Agents (Python / LangGraph)                               │
│                                                               │
│  LangGraph state machine:                                     │
│   ┌──────────────────────────────────────────────────┐        │
│   │ Node A1: Tree-sitter + Gemini 2.5 Pro            │        │
│   │  - parse source, build code map                  │        │
│   │  - every LLM call: insert llm_audit row          │        │
│   │    tagged with user_action_id                    │        │
│   │  - emit SSE progress to backend                  │        │
│   └─────────────────────────┬────────────────────────┘        │
│                             ▼                                 │
│   ┌──────────────────────────────────────────────────┐        │
│   │ Node A2 (scenarios): Claude Sonnet 4.6           │        │
│   │  - dedup via source_path + title_hash (US-1.8)   │        │
│   │  - save test_scenarios rows                      │        │
│   └─────────────────────────┬────────────────────────┘        │
│                             ▼                                 │
│   ┌──────────────────────────────────────────────────┐        │
│   │ Node A2' (testcases): Claude Sonnet 4.6          │        │
│   │  - only for status=Approved scenarios            │        │
│   └─────────────────────────┬────────────────────────┘        │
│                             ▼                                 │
│   ┌──────────────────────────────────────────────────┐        │
│   │ Node A3: Claude Sonnet 4.6                       │        │
│   │  - generate Playwright JSON payload              │        │
│   │  - validate against schema v0.1                  │        │
│   └─────────────────────────┬────────────────────────┘        │
│                             ▼                                 │
│   ┌──────────────────────────────────────────────────┐        │
│   │ Checkpoint: call backend to dispatch runner       │        │
│   └─────────────────────────┬────────────────────────┘        │
└─────────────────────────────┼────────────────────────────────┘
                              │  POST http://runner:3100/execute
                              │  { executionId, userActionId, mode, payload }
                              ▼
┌──────────────────────────────────────────────────────────────┐
│  Runner (Node.js Playwright)                                  │
│                                                               │
│  1. Validate payload against playwright-json-schema-v0.1.json │
│  2. convertJsonToSpec(payload) → .spec.ts                     │
│  3. Spawn Playwright (headless or recorded mode)              │
│  4. Collect logs, screenshots, video                          │
│  5. Upload artifacts to MinIO (bucket=nova-artifacts)         │
│  6. Publish progress via Redis pub/sub: runner:progress:{id}  │
│  7. Return { status, testResults[] }                          │
└───────────────────────────────┬───────────────────────────────┘
                                │
                                ▼
┌──────────────────────────────────────────────────────────────┐
│  Backend collects results                                     │
│  - Save test_executions, test_results                         │
│  - If FAILED → auto-trigger A4 async (new user_action nested) │
│  - Close pipeline_runs (status=COMPLETED/FAILED)              │
│  - Aggregate user_actions totals from llm_audit               │
│  - SSE event action.completed → frontend                      │
└──────────────────────────────────────────────────────────────┘
```

## Cross-cutting concerns

### Tracking hierarchy
`user_action → pipeline_run → llm_call`. Every LLM call carries `user_action_id` (from `X-User-Action-ID` header). Detailed spec: [docs/token-tracking.md](token-tracking.md).

### Authentication
Spring Security + JWT (stateless). Access token TTL 30 min, refresh token 7 days. All `/api/**` routes except `/api/auth/login` require Bearer token.

### SSE progress stream
Backend exposes `GET /api/events/:runId` as an SSE endpoint. Python AI service pushes progress updates to the backend via internal HTTP endpoint `POST /api/internal/pipeline/progress`, which fans out via Spring's `SseEmitter`. One connection per user action; auto-close on COMPLETED/FAILED.

### Selector resolution (A3 → Runner contract)
When the JSON payload specifies `selectorStrategy: "testid"` but the target element has no `data-testid`, the runner attempts the fallback chain in order: `testid → role+name → aria-label → visible text → css → xpath`. Fallback is applied per-step; the resolved selector is logged in the execution report for future prompt tuning.

### LLM cache
Cache key = `SHA256(agent + model + prompt_version + normalized_input)`. Hot store: Redis (TTL 24h for A1, 12h for A2-A3, 0 for A4). Cold store: `llm_cache` table in Postgres (TTL expiry handled by cleanup job).

### Observability
- OpenTelemetry SDK in all 4 services; OTLP export to Tempo (gRPC 4317)
- Single trace ID per user action → spans across backend, ai-agents, runner
- Logs shipped to Loki via Docker JSON driver
- Grafana dashboards provisioned in `infra/grafana/dashboards/`

## Data ownership

| Entity | Owner service | Readers |
|---|---|---|
| `users`, `audit_logs`, `platform_settings` | backend | — |
| `test_scenarios`, `test_cases`, `test_steps` | backend (ORM) | ai-agents (read via SQL) |
| `playwright_tests` | backend | ai-agents, runner |
| `test_executions`, `test_results` | backend (created on runner callback) | all |
| `code_fix_suggestions` | backend (ai-agents writes via backend API) | all |
| `user_actions` | backend | all (for aggregation) |
| `llm_audit` | ai-agents (direct insert) | backend (aggregation), Grafana (metrics) |
| `llm_cache` | ai-agents | — |
| `code_embeddings` | ai-agents | ai-agents (RAG retrieval) |

Writes to the DB are **not shared** between services beyond what the table shows. Most of the time ai-agents reads scenario/testcase data via the backend REST API; direct SQL is reserved for high-volume paths (llm_audit, code_embeddings) to avoid request amplification.

## Deployment topology (PoC)

Single-host Docker Compose on an SK-provided server. Minimum spec: 8 vCPU, 16 GB RAM, 100 GB disk, Docker 24+. All 8 services defined in [infra/docker-compose.yml](../infra/docker-compose.yml).

Production-grade multi-host deployment is **out of scope** for PoC.

## Change log

- **2026-04-24** — Initial architecture doc; all services scaffolded (Sprint 0 bootstrap).
