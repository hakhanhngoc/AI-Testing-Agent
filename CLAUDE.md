# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## What this project is

**NOVA AI-Powered Test Workflow PoC** — 2-month T&M engagement (2026-05-01 → 2026-06-30) FPT delivers to **SK AX (SKT NOVA), team NOVA개발3팀**. Goal: validate the E2E pipeline `Source Code → AI Scenarios → AI Test Cases → AI Playwright JSON → Execute → Results → AI Code Fix`.

As of 2026-04-28, code-wise the repo has shipped through **Phase 2 / P2-S5** (real LLM providers, A3 + A4 + Full Pipeline, async dispatch + SSE bridge, multi-tenant scaffold, Helm chart, Grafana dashboards, HttpOnly cookie auth, PII redaction). Only **P2-S6** (second UAT + perf tuning + prod cutover + senior-eng review) is outstanding. The roadmap dates in this doc and `phase-2-plan.md` are aspirational — they don't gate the work that's already in `main`. See `docs/phase-2-plan.md` for the per-sprint delta and `docs/demo-script-ko.md` for the UAT script.

Authoritative docs (read first for any non-trivial change):
- [NOVA_EXECUTION_PLAN.md](NOVA_EXECUTION_PLAN.md) — **source of truth** for stack, sprint plan, token tracking spec (§9.3). When in conflict with the blueprint/WBS, the execution plan wins.
- [nova_ai_product_blueprint 1.md](nova_ai_product_blueprint%201.md) — solution architecture, data models, screen map, risk register.
- [NOVA_WBS 1.md](NOVA_WBS%201.md) — Agile backlog (8 Epics, 61 user stories), BA effort, sprint mapping.
- [docs/architecture.md](docs/architecture.md) — cross-service request flow + data ownership matrix.
- [docs/token-tracking.md](docs/token-tracking.md) — full §9.3 spec.
- [docs/playwright-json-schema-v0.1.json](docs/playwright-json-schema-v0.1.json) — locked A3↔Runner contract.
- `WhatsApp Image 2026-04-24 *.jpeg` — stakeholder flowcharts (AI Generate Scenario, Dispatch to Runner, Generate Test Cases, Run Full Pipeline).

Tri-lingual expectation: EN (structure/headings), VI (BA annotations), KO (client-facing). Preserve existing language — do not translate fragments unless asked.

## Locked tech stack (per NOVA_EXECUTION_PLAN.md §2)

The stack below was finalized 2026-04-24. It deviates from SOW in three places (approved internally; user chose to not send SK change request for these):

- **Backend:** Java 17 + Spring Boot 3.3 + **Spring AI 1.0** (not LangChain4j) + Flyway + springdoc-openapi + Spring Security/JWT + Spring WebFlux (SSE)
- **AI Agent service:** Python 3.12 + FastAPI + **LangGraph** + DSPy + LlamaIndex + Pydantic v2 + Tree-sitter *(separate microservice — SOW option 2)*
- **Frontend:** React 18 + TypeScript 5 + **Vite 5** (not Umi) + plain **Ant Design 5** (not Ant Design Pro) + Monaco Editor + react-diff-viewer-continued + TanStack Query + Zustand + React Router v6 + i18next
- **Runner:** Node.js 20 + Playwright 1.50+ + Playwright Test runner. Artifact storage: **MinIO** (S3-compatible)
- **Infra:** PostgreSQL 16 + **pgvector** · Redis 7 (cache + pub/sub only — not queue) · **Postgres job queue** via `SELECT ... FOR UPDATE SKIP LOCKED`
- **LLM (tiered):** Gemini 2.5 Pro (A1 — uses 2M context) · Claude Sonnet 4.6 (A2, A3) · Claude Haiku 4.5 (A4)
- **Observability:** OpenTelemetry + Grafana + Loki + Tempo · Promptfoo for prompt regression

Do not propose further stack changes unless the user explicitly invites alternatives. If a choice is genuinely blocking, raise it as a question.

## Architecture invariants (DO NOT violate without updating NOVA_EXECUTION_PLAN.md)

- **4 AI Agents:** A1 Source Analyzer → A2 Scenario/Case Generator (one agent, both jobs) → A3 Playwright JSON Generator → A4 Code Fix. A2 handles scenario AND test case generation — do not split.
- **Playwright JSON Schema v0.1** at `docs/playwright-json-schema-v0.1.json` is the contract between A3 and the Runner. Any change must bump version and update US-7.5, US-3.5, US-4.1, US-4.11.
- **Auto-commit is disabled** by client decision. A4 suggests only — dev applies via download-patch or copy-code. Do not introduce auto-apply flows.
- **Only `status = Approved` scenarios** may generate test cases (flow ảnh 14.01.33). Block with warning otherwise.
- **Tracking hierarchy:** `user_action → pipeline_run → llm_call`. `llm_audit.user_action_id` is `NOT NULL FK` so the parent action **must be created before** the ai-agents call. `AiAgentsClient.testLlm/analyzeSource/generateScenarios` enforce this with `Objects.requireNonNull(userActionId)`. Pattern in any new endpoint that triggers LLM:
  ```java
  UUID actionId = tracking.startAction(userId, ActionType.X, ...);
  try { var result = aiAgentsClient.callX(..., actionId); tracking.complete(actionId); return result; }
  catch (RuntimeException e) { tracking.fail(actionId, e.getMessage()); throw e; }
  ```
- **Mock fixture keys are hardcoded.** `MockLlmProvider._load_fixture` in `ai-agents/src/nova_agents/llm/mock_provider.py` has a `filename_map` keyed on agent string `A1` / `A2_scenario` / `A2_testcase` / `A3` / `A4`. Adding a new agent requires touching that map AND adding a fixture file — both `factory.py` and `mock_provider.py` ship together.
- **`ActionType` enum values** are mirrored in a Postgres CHECK constraint on `user_actions.action_type`. Adding a new value needs (a) the Java enum, (b) a Flyway `V{N}__...sql` migration that drops + recreates the check, (c) the FE label map in `frontend/src/api/usage.ts` `ACTION_TYPE_LABELS`. V2 already extended the V1 baseline list with `SETTINGS_TEST` — follow that template.
- **Internal service-to-service endpoints** (`/api/internal/**`) are unauthenticated by Spring Security config because the Python ai-agents container has no user JWT. They rely on Docker network isolation. TODO Sprint 4: add `X-Internal-Secret` header check before UAT.
- **List pages with related entities** use the `JpaSpecificationExecutor` + `@EntityGraph` override pattern — see `TestCaseRepository.findAll(Specification, Pageable)`. This forces eager fetch only on list paths, leaving point-reads lazy. Reuse for any new list module that joins to scenarios/users/etc.
- **Runner contract is synchronous HTTP, not a queue.** Backend calls `POST :3100/execute` and blocks (on the `executionRunner` thread pool) until the runner returns the full result. Redis pub/sub is used **only** by `runner/src/eventPublisher.ts` to publish lifecycle events (`started` / `validation_failed` / `playwright_finished` / `finished`) that `ExecutionEventStreamController` bridges to the FE EventSource. NOVA_EXECUTION_PLAN.md §2 mentions a Postgres `SELECT ... FOR UPDATE SKIP LOCKED` queue — that's aspirational, not yet wired. Don't reach for BullMQ/Agenda.
- **Cost-cap returns HTTP 429, not 5xx.** Python `LlmCostGuard` raises `CostCapExceeded` pre-call (per-action projection) or post-call (per-action realized); FastAPI handler turns it into structured 429. Backend `CostCapTracker.assertWithinDayCap` raises 429 `cost_cap_user_day_exceeded` per-user-per-day from Redis. New code must propagate 429 through to the FE — don't swallow as generic error.
- **A1 in real-LLM mode emits two `llm_audit` rows per run:** `stage_name=A1_TREESITTER` (provider=`treesitter`, cost=$0 — synthetic audit so the §9.3 ledger stays complete) and `stage_name=A1_GEMINI_ENRICH` (provider=`google_vertex`, real cost). Any new non-LLM agent should follow the synthetic-audit pattern rather than skipping the ledger.
- **Multi-tenancy is enforced in prod (since P2-S6.5), one tenant per user.** SK AX confirmed Q3=yes on 2026-04-28 with sub-decision Q3.1=(c): each user gets their own `tenant_id` (UUID generated at create). V3 added the column, V4 the policies, V6 calls `ENABLE ROW LEVEL SECURITY`. `nova.tenancy.rls-enabled=true` in prod profile, false in dev/CI (mock-mode dev doesn't pay RLS overhead). New tables MUST add `tenant_id` + index AND a `tenant_isolation` policy AND `ENABLE ROW LEVEL SECURITY` in the same migration. **`PLATFORM_ADMIN` role bypasses RLS** by setting `app.tenant_id=''` in `TenantContextFilter` — used for ops support and the cross-tenant cost dashboard. The `DevSeedRunner` admin (`admin@nova.local`) carries this role with sentinel `tenant_id='system'`. Don't assume `tenant_id='default'` anymore — that was the pre-P2-S6.5 single-tenant baseline.
- **Auth is HttpOnly cookie for browsers, Bearer header for non-browser callers.** `/api/auth/login` issues `Set-Cookie: nova_access_token=...; HttpOnly; Secure; SameSite=Lax`. `JwtAuthenticationFilter.extractToken()` reads cookie → `Authorization: Bearer` (curl/postman/service-to-service). FE never sees the JWT — the auth store persists only the `user` object. EventSource uses `withCredentials: true`. (The legacy `?access_token=` query-param fallback for SSE was dropped in P2-S6 A1.)
- **Playwright JSON schema validation runs on PATCH, not just POST.** `PlaywrightSchemaValidator` is invoked by both `PlaywrightTestService.create()` and `update()`, so editing JSON in Monaco can return a schema error. Bypassing the service layer breaks this guarantee.
- **`llm_audit.user_prompt_sample` is encrypted at rest.** `LlmAuditEncryption` (AES-256-GCM, key from `NOVA_AUDIT_ENCRYPT_KEY`) wraps every write and read. Stored format is `"v1:" + base64(iv || ct || tag)`. Empty key = pass-through (local dev only). Anything inserting into `llm_audit` MUST go through `LlmAuditIngestController`'s encrypt step, and anything reading prompt content MUST decrypt via the same bean — direct repo `findByX` without decryption returns ciphertext.

## What's wired up end-to-end today (through P2-S5)

Working flows (auth via HttpOnly cookie, default admin `admin@nova.local / admin1234` from `DevSeedRunner`):

**Foundation (Sprint 1):**
- **Auth:** `POST /api/auth/login` (issues cookie), `POST /api/auth/logout` (clears), `GET /api/auth/me`. JWT 30-min, claim `tenantId` (default `"default"`).
- **ZIP upload (US-7.3):** `POST /api/source/upload`, `GET /api/source/current`, internal `GET /api/internal/source-archive/{id}` (gated by `X-Internal-Secret`, used by Tree-sitter A1).
- **Settings (US-7.4/7.6):** `GET/PATCH /api/settings/{llm,runner}`, `POST /api/settings/llm/test`. API keys env-only.
- **Token tracking (§9.3):** `user_actions` + `llm_audit`, header badge polls `/api/usage/me/summary`, `/settings/usage` drill-down. Python `audit.py` POSTs `/api/internal/llm-audit` with `X-Internal-Secret` header.

**Generation pipeline (Sprint 2 + P2-S1/S2/S3/S4):**
- **A1 Source Analyzer:** Tree-sitter walk over uploaded ZIP (Java + TS/TSX) → optional Gemini 2.5 Pro enrichment pass for `description` + `domainClassification`. Mock mode bypasses both. `POST /agents/a1/analyze`.
- **A2 Scenarios + Test Cases:** Claude Sonnet 4.6, `POST /agents/a2/{scenarios,testcases}`. Backend endpoints `POST /api/scenarios/generate`, `POST /api/test-cases/generate`.
- **A3 Playwright JSON:** Claude Sonnet 4.6, `POST /agents/a3/playwright`. Backend `POST /api/playwright/generate`, `PATCH /api/playwright/{id}` (schema-validated edits, US-4.3).
- **Full Pipeline (US-4.12):** `POST /api/pipeline/run-full` chains A1→A2 scenario→auto-approve→A2 testcase→A3→dispatch synchronously and returns a stage timeline.

**Execution (Sprint 3 + P2-S1/S3/S4):**
- **Async dispatch:** `POST /api/playwright/{id}/dispatch` returns 202 QUEUED immediately; `BackgroundExecutionRunner` (`@Async` on bounded `executionRunner` pool, MDC + SecurityContext copy) calls runner, `ResponsePersister` writes `test_executions` + per-test `test_results` rows.
- **Live status:** `GET /api/executions/{id}/events` (WebFlux SSE) bridges runner Redis pub/sub channel `runs:{executionId}` → `Flux<ServerSentEvent>`. FE `ResultDetailPage` opens EventSource, falls back to 2s polling on error / 15s when SSE healthy.
- **Lists / KPIs:** `GET /api/executions` (filters + pagination), `GET /api/executions/{id}`, `GET /api/executions/summary` (US-5.1), `GET /api/executions/failures` (US-5.2).

**A4 Code Fix (Sprint 4 + P2-S1):**
- `POST /api/fixes/generate` (auto-trigger after failed test or manual retry, tracks as `FIX_SUGGESTION_AUTO` / `FIX_SUGGESTION_RETRY`), `PATCH /api/fixes/{id}` (accept/reject + reason), `GET /api/fixes/{id}/patch` (download unified diff). Claude Haiku 4.5. FE `FixSuggestionPanel` embeds `react-diff-viewer-continued` on `ResultDetailPage`.

**Cost guard (P2-S2/S3 + P2-S6):**
- Python: `LlmCostGuard` per-action pre+post check, Redis-backed under `nova:cost:run:{actionId}` with 1h TTL. Atomic INCRBYFLOAT + EXPIRE in one round-trip; Redis errors degrade open (writes swallowed, reads fall back to 0.0) so a Redis outage doesn't fail user actions over telemetry. Multi-replica safe.
- Backend: `CostCapTracker.assertWithinDayCap(userId)` reads `nova:cost:user:{userId}:{UTC date}` via `INCRBYFLOAT`. `ActionType.consumesLlmBudget()` skips check for `DISPATCH_TO_RUNNER`. Failed actions still bill realized partial spend (no retry-bypass).
- Two key namespaces, two concerns: `nova:cost:run:*` is per-action (Python LLM provider trip), `nova:cost:user:*:*` is per-user-per-day (BE quota).

**Ops (P2-S5):**
- HttpOnly cookie auth, PII redaction (Logback `PiiMaskingConverter` + Python structlog `pii_redactor`).
- Grafana provisioning: 3 dashboards (`nova-llm-cost.json`, `nova-runner.json`, `nova-agent-health.json`), 3 alert rules (cost@80%, queue stuck >5min, audit-emit FK failures), Postgres + Loki + Tempo datasources auto-loaded.
- Helm chart `infra/helm/nova` for backend + ai-agents + runner + frontend (data plane intentionally NOT bundled — operators expected in prod).

**Not wired:**
- LangGraph (`ai-agents/src/nova_agents/graph/` is empty — A1-A4 invoke directly via service layer, not via compiled graphs).
- Postgres `SKIP LOCKED` job queue — runner concurrency = 1 instance today.
- Mid-run cost kill-switch (current cap stops the next call, not an in-flight one).
- SSO (only JWT + local admin) — SK AX confirmed Q4=defer to Phase 3 on 2026-04-28.

## Common commands

```bash
# Dev infra (postgres + redis + minio with bucket init)
docker compose -f infra/docker-compose.yml up -d postgres redis minio minio-init

# Backend — first time only: generate Maven wrapper
cd backend && mvn -N wrapper:wrapper -Dmaven=3.9.9
# Then ongoing dev:
./mvnw spring-boot:run                              # runs on :8080, applies Flyway, seeds admin + sample scenarios + test cases
./mvnw test                                         # full unit + integration suite
./mvnw test -Dtest=AuthServiceTest                  # single test class
./mvnw test -Dtest=AuthServiceTest#login_succeeds   # single test method
./mvnw -DskipTests package                          # build fat JAR

# AI agents (Python)
cd ai-agents
uv venv && source .venv/bin/activate && uv pip install -e .[dev]
uv run uvicorn nova_agents.api:app --reload --port 8000
uv run pytest -v                                    # all tests
uv run pytest tests/test_audit.py                   # single file
uv run ruff check . && uv run ruff format --check . # lint

# Frontend
cd frontend && npm install && npm run dev           # dev server :3000 with /api proxy → :8080
npm run typecheck                                   # tsc --noEmit (CI runs this on PR)
npm run build                                       # vite production build
npm run api:gen                                     # regenerate src/api/generated from BE OpenAPI (BE must be running)

# Runner
cd runner && npm install && npm run playwright:install && npm run dev   # :3100

# Reset DB to re-run Flyway + seeds (destroys data)
docker compose -f infra/docker-compose.yml down -v postgres
docker compose -f infra/docker-compose.yml up -d postgres
# then restart backend so it migrates + seeds fresh
```

The default Spring profile is `dev`. `DevSeedRunner` (admin), `DevScenarioSeedRunner` (8 scenarios), `DevTestCaseSeedRunner` (5 test cases) run via `@CommandLineRunner` with `@Order(10/20/30)` and are idempotent — they no-op when their target table is non-empty. Adding a new seed must use `@Order > 30` so it runs after the dependency chain.

## Local development defaults

- **CI/CD:** GitHub Actions, path-filtered (`.github/workflows/{backend,ai-agents,frontend,runner,docs}.yml`). Only the service whose files changed rebuilds on PR. The ai-agents workflow runs with `LLM_MOCK_MODE=true` so PRs from external contributors don't burn API quota.
- **LLM mock mode is still the default for dev/CI.** `.env.example` ships with `LLM_MOCK_MODE=true`. To go real:
  ```bash
  export ANTHROPIC_API_KEY="sk-ant-..."
  export GOOGLE_VERTEX_PROJECT_ID="..." GOOGLE_APPLICATION_CREDENTIALS="/secrets/vertex-sa.json"
  export NOVA_INTERNAL_SECRET="$(openssl rand -base64 48)"   # both BE + ai-agents read this
  export LLM_MOCK_MODE=false
  ```
  Mock fixtures live in `ai-agents/src/nova_agents/mocks/fixtures/`; mock token counts are proportional to prompt length with `cost_usd=0`, `provider="mock"` so the §9.3 telemetry path is exercised end-to-end.
- **Auth: HttpOnly cookie + Bearer fallback.** `JWT_SECRET` ≥ 64 chars (HS256). Cookie attrs configurable via `nova.auth-cookie.*`. Default admin from `NOVA_SEED_ADMIN_EMAIL/PASSWORD`. No SSO yet.
- **MinIO console at `:9001`** (creds from `MINIO_ROOT_USER` / `MINIO_ROOT_PASSWORD`) — useful for inspecting execution artifacts during runner debugging.
- **`/scenarios/generate` and `/settings/llm/test` require ai-agents to be up.** Backend returns 502 `ai_agents_unreachable` otherwise.

## Priority tier rules (MUST / SHOULD / NICE)

Every WBS user story is tagged MUST / SHOULD / NICE. Split is 29 / 6 / 26. Baseline commit = **MUST-HAVE only**.

- **MUST-HAVE:** required to demo E2E. Build first.
- **SHOULD-HAVE:** pull after MUSTs stable.
- **NICE-TO-HAVE:** Phase 2. REQ doc is `stub` (title + actor + 2-3 AC bullets). Do not elaborate unless user opts in.

When adding/removing/moving a story, update **all of these in one edit**: per-epic table, blueprint §3.0 summary, WBS `SUMMARY` totals (including 94.5h / 97h / 191h).

## BA effort estimation rules (still apply)

Rate card from blueprint §BA Effort Estimation:

| Complexity | Clarification | Req Doc |
|---|---|---|
| Complex | 3h | 4h |
| Medium | 2h | 2.5h |
| Simple | 1h | 1.5h |

NICE-TO-HAVE → `stub` in Req Doc column; stub effort (0.5–1h) absorbed into Clarification. Capacity 200h (1 BA × 40h × 5 weeks). Current utilization ~95.5%. Flag any change pushing total above 200h.

## Editing conventions

- **Dates:** absolute only (`2026-05-14`), never relative (`next week`). The blueprint and WBS are client-facing and must read unambiguously.
- **Story IDs** (`US-4.12`, `SCN-003`, `TC-1042`) are referenced across documents — grep both MD files for old ID before renumbering.
- **Tables** in the WBS use `<br/><br/>` for cell line breaks (client's Markdown viewer compatibility). Preserve — do not convert to real newlines inside table cells.
- Unicode box-drawing diagrams (`│ ┌ ┐ └ ┘ ─`) — verify column alignment visually when editing nearby; one stray char breaks the whole block.
- **New top-level files** should be rare. If new planning content is needed, extend the blueprint, WBS, or NOVA_EXECUTION_PLAN.md.
- **Code comments:** write them sparingly — only when WHY is non-obvious. Don't reference tickets/stories in comments (they rot); put that context in commit messages.
