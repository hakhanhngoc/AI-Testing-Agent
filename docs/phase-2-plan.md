# NOVA Phase 2 Plan (post-UAT hardening)

> Phase 1 (Sprint 0–4) shipped MVP per SOW. Phase 2 is **out of original scope** and
> requires explicit FPT ↔ SK AX agreement before kickoff. This document is the
> internal proposal — review before sending CR to client.

## Window (proposed)

| Sprint | Calendar | Focus | Status |
|---|---|---|---|
| **P2-S1** | 2026-07-01 → 2026-07-15 | Real LLM providers + security hardening + per-test results | ✅ done |
| **P2-S2** | 2026-07-16 → 2026-07-31 | Cost-cap (Python) + Tree-sitter A1 (Java) + per-step screenshot uniqueness | ✅ done |
| **P2-S3** | 2026-08-01 → 2026-08-15 | Async dispatch (poll) + per-user-day cost cap + TS/TSX A1 | ✅ done |
| **P2-S4** | 2026-08-16 → 2026-08-31 | SSE bridge + Gemini A1 enrichment | ✅ done |
| **P2-S5** | 2026-09-01 → 2026-09-15 | K8s helm + multi-tenant RLS + observability + PII redaction + HttpOnly cookies | ✅ done |
| **P2-S6** | 2026-09-16 → 2026-09-30 | Second UAT, perf tuning, prod cutover | planned |

## P2-S1 — Production-readiness Sprint 1 (DELIVERED 2026-07-15)

**Status:** ✅ All 5 work items delivered in this autonomous run.

### Items delivered

1. **X-Internal-Secret header gate** — `nova.internal.secret` shared between
   Spring Boot backend and Python ai-agents. The new `InternalSecretFilter`
   runs after the JWT filter and 401s any `/api/internal/**` request whose
   `X-Internal-Secret` header doesn't constant-time-match the configured
   value. Empty secret = filter disabled (back-compat for local dev). Python
   `emit_audit` automatically attaches the header when `NOVA_INTERNAL_SECRET`
   is set. One env var provisions both services via pydantic Field alias.
2. **AnthropicProvider** for A2/A3/A4 — Claude Sonnet 4.6 (default) / Haiku
   4.5 (A4). Wraps `langchain_anthropic.ChatAnthropic`. JSON-only via
   system-prompt augmentation; defensive `_parse_json` strips markdown
   fences and falls back to `{"_raw": text}` on parse failure. Token
   metadata read from `usage_metadata` (cache-read tokens included when
   the SDK reports them).
3. **VertexProvider** for A1 — Gemini 2.5 Pro via `langchain_google_vertexai.ChatVertexAI`.
   Uses ADC (`GOOGLE_APPLICATION_CREDENTIALS`) — never round-trips the SA
   key through Python. Same JSON-parse contract as Anthropic.
4. **Pricing table + cost computation** — `nova_agents/llm/pricing.py`
   centralizes per-1M-token rates. `calculate_cost(provider, model,
   in_tok, out_tok, cached_tok)` writes the cost into `LlmResponse.cost_usd`
   which `emit_audit` posts unchanged into `llm_audit`. Mock provider stays
   at $0 (table entry for `provider="mock"` is all zeros).
5. **Per-test result parsing** — runner `parseReportFile` reads
   `report.json` (already written by Playwright JSON reporter), walks
   nested suites, and returns one `ParsedTest` per spec with status,
   duration, error message, attachment basenames, and a heuristic
   `failedStepOrder`. Backend `ExecutionService.applyRunnerResponse` now
   persists one `test_results` row per parsed test (was: mirror overall
   status to N rows). Per-test screenshot URLs are matched by basename
   against uploaded MinIO artifacts so each row gets its own screenshot
   when available.

### File-level summary (P2-S1)

- **Backend new** (1): `common/security/InternalSecretFilter.java`
- **Backend extended** (4): `NovaProperties.java` (Internal section),
  `SecurityConfig.java` (filter registration), `application.yml`
  (`nova.internal.*`), `execution/ExecutionService.java` (`persistPerTestResults`
  / `persistMirroredResult` split + basename-keyed screenshot matching)
- **Python new** (3): `llm/pricing.py`, `llm/anthropic_provider.py`,
  `llm/vertex_provider.py`
- **Python extended** (3): `llm/factory.py` (real-provider dispatch),
  `audit.py` (sets `X-Internal-Secret` header), `config.py` (`internal_secret*`
  fields with `NOVA_*` aliases + `populate_by_name=True`)
- **Runner new** (1): `src/report.ts`
- **Runner extended** (2): `src/executor.ts` (parses report.json, returns
  `tests[]`), `src/index.ts` (forwards `tests[]` in HTTP response)
- **Env** (1): `.env.example` adds `NOVA_INTERNAL_SECRET` + header name

### Going-real checklist (operator side)

To actually flip from mock to real for the first time:

```bash
# 1. Provision Anthropic key + Vertex SA
export ANTHROPIC_API_KEY="sk-ant-..."
export GOOGLE_VERTEX_PROJECT_ID="your-gcp-project"
export GOOGLE_APPLICATION_CREDENTIALS="/secrets/vertex-sa.json"

# 2. Generate + share the internal secret (single value, both services)
export NOVA_INTERNAL_SECRET="$(openssl rand -base64 48)"

# 3. Flip mock off
export LLM_MOCK_MODE=false

# 4. Restart ai-agents and backend
```

Post-flip verification: open `/settings/usage` and trigger one Settings →
LLM Provider → [Test] for each agent. Each should show non-zero tokens
with `provider=anthropic|google_vertex` in the drill-down. If audit emit
fails, check both services agree on `NOVA_INTERNAL_SECRET`.

---

## P2-S2 — Sprint 2 (DELIVERED 2026-07-31, partial)

**Status:** ✅ 4 of 4 in-scope items delivered. Async dispatch + SSE
descoped to P2-S3 (too much surface area for one sprint).

### Delivered

#### 1. Cost-cap enforcement (in-process, Python side)

`ai-agents/src/nova_agents/llm/cost_guard.py` — singleton `LlmCostGuard`
that runs both before and after every `LlmProvider.invoke()`:

- **Pre-call**: pessimistic estimate `(prompt_chars / 4 * 1.5) × input_rate
  + max_output_tokens × output_rate`. If `already_spent + projected >
  cap_usd` the call raises `CostCapExceeded`.
- **Post-call**: `record_actual()` adds the realized `cost_usd` to a
  `dict[action_id, float]` accumulator under an asyncio lock so
  subsequent calls in the same `user_action` see the running spend.
- **API layer**: a `@app.exception_handler(CostCapExceeded)` in
  `api.py` turns the exception into a structured 429 with
  `{code, agent, projectedUsd, capUsd, reason}`.

Wired into `AnthropicProvider` and `VertexProvider` invoke methods. Mock
mode returns `cost_usd=0` so the guard never trips during dev/CI.

**Known limitation**: per-user-per-day cap (Redis sorted set) is NOT yet
implemented. Backend property `nova.llm.cost-cap-per-user-per-day-usd`
remains unconsulted — moves to P2-S3 with Redis wiring.

#### 2. Backend `/api/internal/source-archive/{uploadId}` endpoint

`backend/.../source/InternalSourceArchiveController.java` — streams the
ZIP back to the Python ai-agents container so it can run Tree-sitter
without needing its own MinIO SDK + credentials. Gated by the existing
`InternalSecretFilter` (P2-S1). `SourceCodeService.openArchive()` returns
a `SourceArchive(meta, stream, size)` record so callers get accurate
Content-Length without buffering the whole archive in memory.

#### 3. Tree-sitter A1 (Java only)

`ai-agents/src/nova_agents/agents/a1.py` — `TreeSitterA1` walks every
`.java` entry in the uploaded ZIP and emits a CodeMap dict matching
the v0 fixture shape. Extracts:

- Class declarations + per-class annotations (`@RestController`,
  `@Service`, etc).
- Method signatures with name / return type / parameters.
- Spring HTTP endpoints from `@GetMapping/@PostMapping/@PutMapping/
  @DeleteMapping/@PatchMapping/@RequestMapping` on methods, with
  class-level `@RequestMapping` prefix resolved.
- Dependency graph from `@Autowired` / `@Inject` field types.
- Naive domain classification (auth / payment / session / business / ui)
  by class-name keyword + stereotype annotation.

Path: `LLM_MOCK_MODE=true` keeps fixture behaviour. `LLM_MOCK_MODE=false`
routes A1 to the Tree-sitter pipeline; the source ZIP is fetched via
`/api/internal/source-archive/{id}` over the internal-secret-gated
endpoint.

**Known limitation**: TS / TSX support deferred (same code, different
grammar — additive in P2-S3). Components array stays empty for now.
Gemini-based enrichment pass after Tree-sitter (per the original plan)
also deferred — A1 currently returns the Tree-sitter output as-is
because for Java-heavy backends that's already useful.

#### 4. Per-step screenshot filename uniqueness

`runner/src/converter.ts` — `emitStep()` now accepts a context tuple
`(stepIndex, kind)` and prefixes the screenshot filename so duplicate
`target: "after.png"` entries across different steps no longer
overwrite each other. Filenames now look like `step-03-after.png`,
`pre-01-precondition.png`, `step-07-shot.png`.

The existing basename-keyed correlation in
`ExecutionService.pickScreenshotByBasename` (P2-S1.5) automatically
benefits — each test_result row now lands on its own screenshot URL
where Playwright produced one. No FE changes needed.

### File-level summary (P2-S2)

- **Python new** (3): `agents/__init__.py`, `agents/a1.py`,
  `llm/cost_guard.py`
- **Python extended** (3): `api.py` (cost-cap 429 handler + Tree-sitter
  A1 path + `_fetch_source_archive`), `llm/anthropic_provider.py`
  (pre+post guard), `llm/vertex_provider.py` (pre+post guard)
- **Backend new** (1): `source/InternalSourceArchiveController.java`
- **Backend extended** (1): `source/SourceCodeService.java`
  (`openArchive` + `SourceArchive` record)
- **Runner extended** (1): `src/converter.ts` (step-indexed screenshot
  filenames; backward-compatible — passes existing converter.test.ts)

### Descoped to P2-S3

#### Async dispatch via Redis pub/sub + SSE

Originally planned for P2-S2 but deprioritized — the synchronous
dispatch path works fine for demo flows under 5 minutes (which covers
the entire UAT suite). Doing this properly requires:

- Runner: ioredis client, publish lifecycle events
  (`started`/`test_passed`/`test_failed`/`finished`)
- Backend: Reactive WebFlux SSE endpoint bridging Redis subscriber to
  HTTP `Flux<ServerSentEvent>`
- BE: Dispatch returns 202 immediately, status flips QUEUED → RUNNING →
  final via separate thread/listener
- FE: `EventSource` subscription on ResultDetailPage; `useQuery`
  refetch on each event

That's at least 1.5 sprints of careful work given the 3-language reach.
Splitting it out into P2-S3 means we ship the focused security +
correctness work in P2-S2 cleanly.

### Going-real checklist (post P2-S2)

To actually exercise the Tree-sitter path, the operator now needs the
P2-S1 setup PLUS:

```bash
# 1. Tree-sitter grammars are part of pyproject — rerun pip install if you upgraded
cd ai-agents && uv pip install -e .

# 2. Confirm /api/internal/source-archive works with the secret
curl -H "X-Internal-Secret: $NOVA_INTERNAL_SECRET" \
     http://localhost:8080/api/internal/source-archive/<uploadId> \
     -o /tmp/check.zip

# 3. Trigger A1 with a real upload — token usage page should show
#    provider="treesitter" model="treesitter-java-1.0" with cost=0 USD
```

---

## P2-S3 — Sprint 3 (DELIVERED 2026-08-15, partial)

**Status:** ✅ 4 of 4 in-scope items delivered. SSE bridge and Gemini
enrichment moved to P2-S4. The ergonomic pieces of "async with live
progress" still ship via 2-second FE polling.

### Delivered

#### 1. Async dispatch (BE @Async + FE polling)

`POST /api/playwright/{id}/dispatch` now returns 202 with the QUEUED
execution row immediately; the runner call runs on the
`executionRunner` thread pool (core 2, max 8, queue 32, caller-runs
back-pressure). Touch points:

- `[backend/.../common/config/AsyncConfig.java](backend/src/main/java/com/fpt/nova/common/config/AsyncConfig.java)`
  — `@EnableAsync` + bounded `ThreadPoolTaskExecutor` with a
  `TaskDecorator` that copies MDC + SecurityContext into the worker
  thread.
- `[backend/.../execution/BackgroundExecutionRunner.java](backend/src/main/java/com/fpt/nova/execution/BackgroundExecutionRunner.java)`
  — `@Async("executionRunner") runInBackground(...)`. Flips QUEUED →
  RUNNING, calls runner, hands off to `ResponsePersister`, completes
  user_action.
- `[backend/.../execution/ResponsePersister.java](backend/src/main/java/com/fpt/nova/execution/ResponsePersister.java)`
  — extracted from `ExecutionService` so the sync (Full Pipeline) and
  async paths share the same response→DB mapping.
- `ExecutionService.createQueuedExecution` returns an `AsyncDispatchHandle`
  bundle (detail + actionId + payload + runnerEnv + mode); the
  controller fires the bg runner and responds 202.
- ResultDetailPage `useQuery` now has
  `refetchInterval: query => status === 'QUEUED' || 'RUNNING' ? 2000 : false`
  with `placeholderData: prev` so the page doesn't flicker.
- A blue "Queued / Running" Alert sits at the top of the page when
  status is non-terminal, with text explaining the auto-refresh.

Full Pipeline (`/api/pipeline/run-full`) intentionally keeps the
synchronous `dispatch()` path so its result modal can render the final
status timeline before responding.

#### 2. Per-user-per-day cost cap (BE Redis counter)

`[backend/.../usage/CostCapTracker.java](backend/src/main/java/com/fpt/nova/usage/CostCapTracker.java)`
— `assertWithinDayCap(userId)` reads `nova:cost:user:{userId}:{UTC date}`
and throws 429 `cost_cap_user_day_exceeded` when the running total
crosses `nova.llm.cost-cap-per-user-per-day-usd`. `recordSpend(userId,
costUsd)` does an atomic `INCRBYFLOAT` after each `complete()` /
`fail()` aggregation. Keys expire 25h after creation so a missed day
doesn't carry over.

`ActionTrackingService` now calls these in `startAction` /
`complete` / `fail`. Action types that don't consume LLM budget
(currently just `DISPATCH_TO_RUNNER`) bypass the check via
`ActionType.consumesLlmBudget()`. Failed actions still bill — the
realized partial spend goes against the cap so retries can't bypass
the budget.

Redis was a dependency-only package since Sprint 0; this is the first
code path that actually uses it. Failure modes are logged and
swallowed so a Redis outage doesn't fail user actions over telemetry.

#### 3. TypeScript / TSX A1 Tree-sitter

`agents/a1.py` `_parse_typescript_file()` walks `.ts` / `.tsx` files
via `tree_sitter_languages.get_parser('typescript' / 'tsx')` and:

- Collects every `class_declaration` into `_ParsedClass` so `modules`
  reflects FE-side classes too.
- Detects React components: any exported `class_declaration`,
  `function_declaration`, or `lexical_declaration` (arrow / function
  expression) whose name starts with an uppercase letter is added to
  the `components` array with `{name, filePath, kind, module, exports}`.

The summary `componentsFound` count now reflects real numbers when
the archive contains a frontend module. `.d.ts` files are excluded.
Endpoint detection from axios/fetch call sites is deferred — that
needs heuristic recognition and matters less for the current
backend-heavy SK NOVA target codebases.

#### 4. Plan doc updated

This document — sprint table refreshed, descopes documented.

### File-level summary (P2-S3)

- **Backend new** (4): `common/config/AsyncConfig.java`,
  `execution/BackgroundExecutionRunner.java`,
  `execution/ResponsePersister.java`, `usage/CostCapTracker.java`
- **Backend extended** (3): `execution/ExecutionService.java` (split
  sync vs async path; extracted `prepareExecution`; added
  `createQueuedExecution` + `markErrored`),
  `execution/ExecutionController.java` (dispatch returns 202 + fires
  bg runner), `usage/ActionTrackingService.java` (cost-cap pre-check +
  post-record), `usage/model/ActionType.java` (`consumesLlmBudget()`)
- **Python extended** (1): `agents/a1.py` (TS/TSX walker)
- **Frontend extended** (2): `pages/ResultDetailPage.tsx` (polling +
  status banner), `pages/PlaywrightDetailPage.tsx` (async-friendly
  dispatch toast)

### Known limitations / descoped to P2-S4

- **No SSE bridge yet** — FE polls every 2s while non-terminal. For
  the typical sub-minute test that's fine; for a 10-minute suite
  that's 300 polls. P2-S4 swaps this for SSE via a Redis pub/sub
  bridge from the runner.
- **No FE component endpoint detection** — TS/TSX A1 doesn't yet
  parse axios/fetch calls. Out of P2-S3 scope; P2-S4 picks it up.
- **No Gemini enrichment over Tree-sitter** — A1's `description` and
  `domainClassification` fields stay heuristic. Real LLM enrichment
  requires `LLM_MOCK_MODE=false` + budgeting which can wait until
  the production cutover sprint.
- ~~**Cost-cap Redis counter is process-local-friendly**~~ — closed in
  P2-S6 A3 (2026-04-28). `LlmCostGuard` now keys
  `nova:cost:run:{actionId}` in Redis (1h TTL), atomic INCRBYFLOAT +
  EXPIRE, Redis errors degrade open. Multi-replica ai-agents safe.
- **No `__zero-cost handler__` for runaway agents** — the cost cap
  records SPENT cost. A runaway agent that's blowing the budget
  in-flight before `complete()` runs won't be stopped. Pairing the
  Python LlmCostGuard's per-call estimate with the BE per-day counter
  closes most of the gap; a true real-time mid-run kill switch is a
  P2-S4+ stretch goal.

### Going-real verification (post P2-S3)

```bash
# 1. Trigger a normal dispatch — page should land on QUEUED, flip
#    through RUNNING, then PASSED/FAILED without manual refresh.
#    Network tab will show /api/executions/{id} polled every 2s.

# 2. Test the cost cap by setting the per-day budget low:
export LLM_MAX_COST_PER_USER_PER_DAY=0.001  # $0.001
# Run a real-LLM scenario generation; first call lands fine, second
# call gets 429 cost_cap_user_day_exceeded.
# Reset:
redis-cli DEL "nova:cost:user:<userId>:<UTC date>"

# 3. TS/TSX A1: upload a frontend repo zip, hit Generate Scenarios,
#    inspect the audit drilldown — provider=treesitter, model=
#    treesitter-java-1.0, but the resulting CodeMap shows non-empty
#    components array.
```

---

## P2-S4 — Sprint 4 (DELIVERED 2026-08-31, partial)

**Status:** ✅ 2 of 6 work items delivered (SSE + Gemini enrichment).
K8s/RLS/observability/PII descoped to P2-S5 — those are full
ops-engineering workstreams better tackled with FPT senior eng + SK
NOVA ops together.

### Delivered

#### 1. SSE bridge (runner Redis pub + BE WebFlux SSE + FE EventSource)

Live status updates stop relying on 2-second polling alone.

- **Runner** — `[runner/src/eventPublisher.ts](runner/src/eventPublisher.ts)` —
  ioredis singleton publishing four lifecycle events on
  `runs:{executionId}`:
  - `started` at the top of `runOne()` (immediate signal to FE that
    QUEUED → RUNNING transition happened)
  - `validation_failed` if Ajv rejects the v0.1 payload
  - `playwright_finished` between Playwright exit and artifact upload
    (lets FE show "uploading screenshots…" while MinIO writes happen)
  - `finished` after artifact upload + cleanup, with
    `{status, artifactCount, testCount, elapsedMs}`
  - All publishes are fire-and-forget — Redis outage just degrades to
    polling.
- **Backend** — `[ExecutionEventStreamController.java](backend/src/main/java/com/fpt/nova/execution/ExecutionEventStreamController.java)` —
  reactive `GET /api/executions/{id}/events` returning
  `Flux<ServerSentEvent<Object>>`. First message is a DB snapshot of
  the current `ExecutionDetail` so the client always has a starting
  state. Live tail subscribes to the Redis channel via
  `ReactiveStringRedisTemplate.listenToChannel`. 25-second heartbeat
  comments keep proxies from idling out. Hard 30-minute connection
  cap. Auto-completes on `finished` / `validation_failed`.
- **Auth for SSE** — `EventSource` can't carry custom headers, so
  `[JwtAuthenticationFilter.java](backend/src/main/java/com/fpt/nova/common/security/JwtAuthenticationFilter.java)`
  was extended with `extractToken()`: pulls Bearer header normally;
  for paths matching `/api/executions/*/events`, also accepts
  `?access_token=` query param. PoC trade-off — query-param JWTs
  show up in proxy logs. P2-S5 hardening swaps FE auth to
  HttpOnly cookies so `withCredentials: true` carries the same JWT.
- **Frontend** — `[ResultDetailPage.tsx](frontend/src/pages/ResultDetailPage.tsx)`
  opens `EventSource(eventStreamUrl(id, accessToken))` when status
  is non-terminal. Each lifecycle event invalidates the React Query
  detail cache → refetches the full row. Polling stays as a safety
  net but slows from 2s to 15s once `sseHealthy` flips true; reverts
  to 2s on `EventSource.onerror`. Cleanup on unmount or terminal
  status.

#### 2. Gemini enrichment for A1

`api.py` `_enrich_codemap_with_gemini(code_map, user_action_id)` —
runs after the Tree-sitter walk in real-LLM mode. Sends a compact
summary (module names + class lists + endpoint paths + component
names) to Gemini 2.5 Pro via the existing VertexProvider. Asks
Gemini for two things only:

1. One short (≤80 char) description per module.
2. Reassign each class into one of `auth | payment | session |
   business | ui` based on name + endpoint context.

The Tree-sitter output remains the source of truth for
`endpoints`, `dependencyGraph`, `modules.classes`, and `components`.
Enrichment is **purely additive** to descriptive fields — Gemini
can't invent module names or classes; the merger drops anything
not present in the structural map (prompt-injection / hallucination
defense).

Audit emits two rows for the A1 user_action when not in mock mode:
- `A1_TREESITTER` (provider=treesitter, cost=0)
- `A1_GEMINI_ENRICH` (provider=google_vertex, real cost via VertexProvider's pricing)

The P2-S2 cost guard sees the real Gemini call too — if a tenant
has already burned the per-run cap on the structural pass (impossible
today since Tree-sitter is free, but the design holds), the
enrichment call gets 429'd and A1 returns the un-enriched map.
Gemini failures (network / rate limit / parse error) are swallowed
and the un-enriched map is returned.

`CostCapExceeded` propagates so the API turns it into a 429.

### Descoped to P2-S5

These are infra / deployment items that need ops-side coordination
beyond pure code. Each is roughly a self-contained sprint.

- **K8s Helm chart** — needs SK NOVA's preferred K8s flavor confirmed
  (vanilla / OpenShift / EKS-style)
- **Multi-tenant RLS** — needs client confirmation that multi-tenancy
  is actually required for production (open question #3)
- **Observability dashboards** — Grafana / Loki / Tempo charts +
  alerts. Needs cost-cap thresholds and SLO targets agreed first.
- **PII redaction in logs** — Logback/structlog filters. Small but
  cross-language; pairs naturally with the K8s log-shipper config.

### File-level summary (P2-S4)

- **Runner new** (1): `src/eventPublisher.ts`
- **Runner extended** (1): `src/executor.ts` (4 lifecycle publishes)
- **Backend new** (1): `execution/ExecutionEventStreamController.java`
- **Backend extended** (1): `common/security/JwtAuthenticationFilter.java`
  (query-param JWT for SSE paths)
- **Frontend extended** (2): `api/executions.ts` (`eventStreamUrl`),
  `pages/ResultDetailPage.tsx` (EventSource hook + dynamic poll interval)
- **Python extended** (1): `api.py` (`_enrich_codemap_with_gemini`)

### Going-real verification (post P2-S4)

```bash
# 1. SSE — open ResultDetailPage during a run, check Network tab:
#    /api/executions/{id}/events stays open as `text/event-stream`
#    for the entire run. Polling /api/executions/{id} drops to 15s
#    intervals once SSE is connected.

# 2. SSE auth — paste the SSE URL into a curl with no auth → 401.
#    Add ?access_token=$(jwt) → 200 + event stream.

# 3. Gemini enrichment — flip LLM_MOCK_MODE=false, trigger A1 from
#    Settings → Source Code → "Generate scenarios from this source".
#    /settings/usage drilldown shows BOTH:
#      stage=A1_TREESITTER provider=treesitter cost=$0
#      stage=A1_GEMINI_ENRICH provider=google_vertex cost=$0.0X
#    The resulting CodeMap modules have non-empty `description` fields.
```

---

## P2-S5 — Sprint 5 (DELIVERED 2026-09-15)

**Status:** ✅ All 5 work items shipped. Each is a self-contained
foundation — production rollout still needs ops-side coordination
(SK NOVA cluster choice, RLS enable runbook, dashboard threshold
tuning, secret rotation), so going-real is gated on the joint review
in P2-S6.

### Delivered

#### 1. HttpOnly-cookie auth (cookie issue + read + clear, FE switch)

`/api/auth/login` now issues a `Set-Cookie: nova_access_token=...;
HttpOnly; Secure; SameSite=Lax; Max-Age=<jwt-ttl>` alongside the legacy
JSON body. The new `/api/auth/logout` endpoint clears the cookie. The
JWT filter reads the cookie first, then falls back to the
`Authorization: Bearer` header, then the legacy SSE `?access_token=`
query param. Frontend stops needing the query-param fallback once the
cookie is present and constructs `EventSource(url, {withCredentials:
true})` so SSE auth works without leaking tokens to proxy access logs.

- `[backend/.../auth/AuthCookieService.java](backend/src/main/java/com/fpt/nova/auth/AuthCookieService.java)` —
  ResponseCookie builder with the security attrs configurable via
  `nova.auth-cookie.*`.
- `[backend/.../common/security/JwtAuthenticationFilter.java](backend/src/main/java/com/fpt/nova/common/security/JwtAuthenticationFilter.java)`
  — extracted `extractToken()` now does cookie → header → query-param
  in that order; the SSE query-param path is documented as a one-release
  back-compat fallback (drop in P2-S6).
- `[backend/.../auth/AuthController.java](backend/src/main/java/com/fpt/nova/auth/AuthController.java)`
  — login + logout cookie wiring.
- `[backend/.../common/security/SecurityConfig.java](backend/src/main/java/com/fpt/nova/common/security/SecurityConfig.java)`
  — adds `/api/auth/logout` to the public matcher set so an expired
  session can still clear its cookie.
- `[frontend/src/api/client.ts](frontend/src/api/client.ts)` — Bearer
  header retained as transitional belt-and-braces while the cookie
  rolls out; remove in P2-S6.
- `[frontend/src/api/auth.ts](frontend/src/api/auth.ts)` +
  `[App.tsx](frontend/src/App.tsx)` — onLogout fires
  `POST /api/auth/logout` before clearing local state.
- `[frontend/src/pages/ResultDetailPage.tsx](frontend/src/pages/ResultDetailPage.tsx)`
  — `EventSource(url, {withCredentials: true})` so the SSE bridge
  rides on the cookie.

#### 2. PII redaction in logs (Java + Python)

Both stacks now scrub email addresses, `Authorization: Bearer ...`
segments, and IPv4 addresses out of log message bodies before they
reach stdout (and downstream, Loki). UUIDs (user IDs, action IDs,
execution IDs) are intentionally preserved because cross-service log
correlation depends on them. LLM `user_prompt` content is NOT scrubbed —
that would corrupt the prompt; the proper hardening is encryption-at-rest
on `llm_audit.user_prompt_sample`, deferred to P2-S6.

- `[backend/.../common/observability/PiiMaskingConverter.java](backend/src/main/java/com/fpt/nova/common/observability/PiiMaskingConverter.java)`
  — Logback `%masked` converter.
- `[backend/.../resources/logback-spring.xml](backend/src/main/resources/logback-spring.xml)`
  — pattern `%masked` replaces the default `%msg`.
- `[ai-agents/src/nova_agents/logging.py](ai-agents/src/nova_agents/logging.py)`
  — structlog `pii_redactor` processor walks every string field
  (including nested dicts/lists) and applies the same regex set.
- Wired into the FastAPI lifespan in
  `[ai-agents/src/nova_agents/api.py](ai-agents/src/nova_agents/api.py)`
  via `configure_structlog()` so the first log line is already filtered.

#### 3. Multi-tenant RLS scaffolding (schema + JWT plumbing, RLS off by default)

Per CLAUDE.md open question #3, multi-tenancy is **gated on client
confirmation**. This sprint ships the foundation so a single
`helm upgrade --set NOVA_TENANCY_RLS_ENABLED=true` plus a per-table
`ENABLE ROW LEVEL SECURITY` gets multi-tenant isolation live, without
disturbing the single-tenant deployment.

- `[backend/.../resources/db/migration/V3__add_tenant_id.sql](backend/src/main/resources/db/migration/V3__add_tenant_id.sql)`
  — adds `tenant_id VARCHAR(50) NOT NULL DEFAULT 'default'` to every
  business table + an index. Rebuilds `daily_usage_summary` to surface
  `tenant_id` for per-tenant cost dashboards.
- `[backend/.../resources/db/migration/V4__rls_policies.sql](backend/src/main/resources/db/migration/V4__rls_policies.sql)`
  — creates per-table `tenant_isolation` policies but does NOT call
  `ENABLE ROW LEVEL SECURITY`. Activation is a deliberate ops step.
- `[backend/.../auth/User.java](backend/src/main/java/com/fpt/nova/auth/User.java)`
  + `[JwtService.java](backend/src/main/java/com/fpt/nova/auth/JwtService.java)`
  — `tenant_id` column on the entity, mirrored as the `tenantId` JWT
  claim.
- `[backend/.../common/security/UserPrincipal.java](backend/src/main/java/com/fpt/nova/common/security/UserPrincipal.java)`
  + `[JwtAuthenticationFilter.java](backend/src/main/java/com/fpt/nova/common/security/JwtAuthenticationFilter.java)`
  — principal carries `tenantId`; default `"default"` if the claim is
  absent (single-tenant tokens still produce a non-null principal).
- `[backend/.../common/security/TenantContextFilter.java](backend/src/main/java/com/fpt/nova/common/security/TenantContextFilter.java)`
  — runs after JWT, executes `SET LOCAL app.tenant_id = '<jwtClaim>'`
  on the JDBC connection so RLS policies match. Gated by
  `nova.tenancy.rls-enabled` (default false).

#### 4. Grafana dashboards + alert rules

Three starter dashboards, two datasources, three alert rules — all
provisioned at Grafana startup so a fresh container comes up with the
NOVA folder populated:

- `[infra/grafana/dashboards/nova-llm-cost.json](infra/grafana/dashboards/nova-llm-cost.json)`
  — total cost today / 7d, cost-per-hour by provider, top spenders
  table, cost per agent (stage_name).
- `[infra/grafana/dashboards/nova-runner.json](infra/grafana/dashboards/nova-runner.json)`
  — queue depth (with thresholds), executions-per-hour by status,
  duration p50/p95, recent failures table.
- `[infra/grafana/dashboards/nova-agent-health.json](infra/grafana/dashboards/nova-agent-health.json)`
  — A1-A4 success rate, p50/p95 latency per stage, recent failures,
  audit-emit FK failure count from Loki.
- `[infra/grafana/provisioning/datasources/nova.yaml](infra/grafana/provisioning/datasources/nova.yaml)`
  — wires Postgres / Loki / Tempo with the connection details from
  the standard `.env`.
- `[infra/grafana/provisioning/alerting/nova-rules.yaml](infra/grafana/provisioning/alerting/nova-rules.yaml)`
  — three managed alerts: cost approaching cap (80% of
  `LLM_MAX_COST_PER_USER_PER_DAY`), runner queue stuck >5min,
  audit-emit FK failures spike. Thresholds are starters — tune with
  SK NOVA ops in P2-S6.
- `[infra/docker-compose.yml](infra/docker-compose.yml)` — Grafana
  service mounts the new provisioning dirs and inherits the Postgres
  connection vars.

#### 5. K8s Helm starter chart

Production-leaning chart for the four application services. Stateful
dependencies (postgres, redis, minio) are intentionally NOT bundled —
production runs them via dedicated operators per the runbook in the
chart README.

- `[infra/helm/nova/Chart.yaml](infra/helm/nova/Chart.yaml)` +
  `[values.yaml](infra/helm/nova/values.yaml)` — chart manifest +
  default values. `secrets.existing` references a single
  `nova-secrets` Kubernetes secret holding all the runtime credentials.
- `[infra/helm/nova/templates/_helpers.tpl](infra/helm/nova/templates/_helpers.tpl)`
  — common labels, image-ref builder, secret-keyed env helper.
- `templates/{backend,ai-agents,runner,frontend}-deployment.yaml`
  — Deployment + Service per component. Backend gets full Spring
  Actuator probes; ai-agents mounts the Vertex SA secret; runner gets
  a 1Gi `emptyDir: {medium: Memory}` for `/dev/shm` (Chromium needs it).
- `[templates/ingress.yaml](infra/helm/nova/templates/ingress.yaml)`
  — single Ingress fronting `/api` (backend) + `/` (frontend) with
  the SSE-friendly nginx annotations (`proxy-buffering: off`,
  30-min read/send timeouts).
- `[infra/helm/nova/README.md](infra/helm/nova/README.md)` — secret
  creation, install, and going-real verification.

### File-level summary (P2-S5)

- **Backend new** (4): `auth/AuthCookieService.java`,
  `common/observability/PiiMaskingConverter.java`,
  `common/security/TenantContextFilter.java`,
  `resources/logback-spring.xml`
- **Backend extended** (6): `common/config/NovaProperties.java`
  (auth-cookie config), `common/security/JwtAuthenticationFilter.java`
  (cookie + tenantId), `common/security/SecurityConfig.java`
  (TenantContextFilter wiring + logout matcher),
  `common/security/UserPrincipal.java` (tenantId field),
  `auth/AuthController.java` (cookie issue + logout),
  `auth/JwtService.java` (tenantId claim), `auth/User.java`
  (tenant_id column), `resources/application.yml` (cookie + tenancy
  properties)
- **Backend new migrations** (2):
  `db/migration/V3__add_tenant_id.sql`,
  `db/migration/V4__rls_policies.sql`
- **Python new** (1): `nova_agents/logging.py`
- **Python extended** (1): `nova_agents/api.py` (call
  `configure_structlog()` in lifespan)
- **Frontend extended** (4): `api/client.ts` (P2-S5 doc), `api/auth.ts`
  (logout method), `App.tsx` (onLogout BE call),
  `pages/ResultDetailPage.tsx` (EventSource withCredentials)
- **Infra new** (10): `grafana/dashboards/nova-llm-cost.json`,
  `nova-runner.json`, `nova-agent-health.json`,
  `grafana/provisioning/dashboards/nova.yaml`,
  `grafana/provisioning/datasources/nova.yaml`,
  `grafana/provisioning/alerting/nova-rules.yaml`,
  `helm/nova/Chart.yaml`, `helm/nova/values.yaml`,
  `helm/nova/templates/*.{yaml,tpl}` (5 templates),
  `helm/nova/README.md`
- **Infra extended** (1): `docker-compose.yml` (grafana provisioning
  mounts + Postgres env)

### Going-real verification (post P2-S5)

```bash
# 1. HttpOnly cookie path
curl -i -c /tmp/cookies.txt -H 'Content-Type: application/json' \
  -d '{"email":"admin@nova.local","password":"admin1234"}' \
  http://localhost:8080/api/auth/login
# Expect: 200 + Set-Cookie: nova_access_token=eyJ...; HttpOnly; SameSite=Lax
curl -s -b /tmp/cookies.txt http://localhost:8080/api/auth/me
# Expect: 200 with user info — no Authorization header sent

# 2. PII redaction — check stdout from a request that triggers a log line
#    containing a fake email or IP. The log should show <email> / <ip>.
docker logs nova-backend 2>&1 | grep -i "<email>\|<ip>\|Bearer <token>"

# 3. Multi-tenant scaffolding — V3 + V4 ran cleanly
docker exec nova-postgres psql -U nova -d nova -c \
  "SELECT column_name FROM information_schema.columns WHERE table_name='test_scenarios' AND column_name='tenant_id';"
# Expect: tenant_id row.
docker exec nova-postgres psql -U nova -d nova -c \
  "SELECT polname FROM pg_policy WHERE polrelid='test_scenarios'::regclass;"
# Expect: tenant_isolation row (policy exists but RLS is OFF until ENABLE).

# 4. Grafana dashboards
docker compose -f infra/docker-compose.yml up -d grafana
open http://localhost:3001  # admin / nova_grafana_dev_change_me
# NOVA folder should contain LLM cost / Runner / Agent health dashboards.

# 5. Helm chart lint
helm lint infra/helm/nova
helm template nova infra/helm/nova --debug | head -100
# Confirm Deployments + Services for backend/ai-agents/runner/frontend.
```

### Known limitations / carried to P2-S6

- ~~**HttpOnly-cookie rollout is dual-path**~~ — closed in P2-S6 A1
  (2026-04-28). Bearer-header attachment removed from
  `frontend/src/api/client.ts` (and the FE `accessToken` field
  removed from the auth store entirely — JWT now lives only in the
  HttpOnly cookie). The `?access_token=` query-param branch in
  `JwtAuthenticationFilter` is gone; `EventSource(url, {withCredentials:
  true})` carries the cookie. Bearer header support stays for
  non-browser callers (curl/postman/service-to-service).
- **PII redaction is regex-only** — covers email/IP/Bearer but won't
  catch every PII shape (phone numbers, names embedded in stack traces,
  source code that happens to contain test fixtures with PII).
  ~~Encrypt `llm_audit.user_prompt_sample` at rest in P2-S6 to close
  the source-code-prompt gap.~~ Encryption-at-rest closed in P2-S6 A2
  (2026-04-28): V5 migration adds the column, `LlmAuditEncryption`
  (AES-256-GCM, key from `NOVA_AUDIT_ENCRYPT_KEY`) wraps writes and
  reads. Python-side capture of the prompt sample remains a follow-up
  ticket.
- **RLS not enabled by default** — Flyway V4 creates the policies
  but `ALTER TABLE ... ENABLE ROW LEVEL SECURITY` is a deliberate ops
  step. Single-tenant deploys see zero overhead; multi-tenant rollout
  follows the runbook in the Helm chart README.
- **Grafana alert thresholds are starters** — 80% of cap, 5-min queue
  age, 15-min audit-emit lookback. Tune with SK NOVA ops once we have
  a week of UAT-grade traffic to baseline against.
- **Helm chart skips data plane** — no Postgres/Redis/MinIO templates
  by design (production uses operators). For an all-in-one smoke-test
  cluster, layer on Bitnami subcharts or ship a separate `nova-data`
  chart in P2-S6.
- **No k8s NetworkPolicy / PodSecurityPolicy** — chart relies on
  cluster default policies. Hardening those is part of the SK NOVA
  ops handoff in P2-S6.

## P2-S6 — Sprint 6 (in progress, 2026-09-16 → 2026-09-30)

Tuần 1 (A1+A2+A3) hoàn tất 2026-04-28. Tuần 2 (A4-C5) đang chạy song song
với P2-S6.5 RLS sprint.

1. Second UAT with SK NOVA — same script as `docs/demo-script-ko.md`
   but with `LLM_MOCK_MODE=false`.
2. Performance tuning (A4+A5) — see [docs/p2s6-perf-checklist.md](p2s6-perf-checklist.md)
   for EXPLAIN ANALYZE templates, Hibernate stats config, JVM heap
   targets, and the V8 index candidate list. Run after staging has
   ≥1 day of UAT traffic.
3. Production cutover — DNS, TLS certs, secrets vault, runbook
   handoff to SK NOVA ops, on-call rotation.
4. Code review pass with FPT senior eng.

## P2-S6.5 — Multi-tenancy enablement (2026-09-16 → 2026-09-25, parallel with P2-S6)

Triggered by SK AX answer to Q3 (2026-04-28): multi-tenancy is REQUIRED
for PoC. Sub-decisions: 1 tenant = 1 user (Q3.1=c), platform admin
manual create (Q3.2=a), `PLATFORM_ADMIN` role bypasses RLS (Q3.3=a),
UAT must demo 2 tenants (Q3.4=b). User confirmed parallel-with-P2-S6
absorption (T1=B), senior BE FPT available (T2=yes), default admin
gets `PLATFORM_ADMIN` (T3).

Total ~8 dev days (down from initial 10 because Q3.1=c removes the
separate Tenant CRUD; user create = tenant create implicitly).

1. **V6 — Enable RLS** — `ALTER TABLE … ENABLE ROW LEVEL SECURITY`
   for every tenant-aware table. Policies from V4 already exist.
2. **Per-user tenant auto-assign** — on user create, generate
   `tenant_id = UUID()`. No separate tenant table. The `User` entity's
   existing `tenant_id` column does double duty.
3. **`PLATFORM_ADMIN` role** — new `Role` enum value + V7 migration
   updating `users.role` CHECK constraint. `TenantContextFilter` skips
   `SET LOCAL app.tenant_id` when principal has this role; effectively
   the request runs without RLS (Postgres `current_setting('app.tenant_id', true)`
   returns NULL → policy `tenant_id = NULL` matches no row UNLESS
   bypass is explicit). Implementation: filter sets `app.tenant_id = ''`
   for PLATFORM_ADMIN and policies match `tenant_id = current_setting(...)
   OR current_setting(...) = ''`.
4. **Admin user CRUD** — `POST /api/admin/users`, `GET /api/admin/users`
   (paginated), `DELETE /api/admin/users/{id}`. Gated by
   `@PreAuthorize("hasRole('PLATFORM_ADMIN')")`. `POST` auto-assigns a
   fresh `tenant_id`.
5. **Flip prod profile** — `nova.tenancy.rls-enabled=true` in
   `application-prod.yml` (or via Helm `values-prod.yaml`). Dev/CI keep
   it false — no RLS overhead in mock mode.
6. **Multi-tenant smoke test** — admin creates 2 users (`alice@test`,
   `bob@test`); each uploads a distinct ZIP; alice's `GET /api/scenarios`
   returns 0 of bob's rows; vice-versa. PLATFORM_ADMIN sees both.
7. **Grafana cost dashboard tenant breakdown** — extend
   `infra/grafana/dashboards/nova-llm-cost.json` with a
   `cost_usd by tenant_id, day` panel. The `daily_usage_summary`
   materialized view already carries `tenant_id` (V3).
8. **Runbook** — `infra/helm/nova/README.md` documents the prod RLS
   enable: helm-set tenancy flag, run V6, verify policies engaged.

### Default admin migration

The `DevSeedRunner`-seeded `admin@nova.local` becomes
`role=PLATFORM_ADMIN`, `tenant_id='system'` (sentinel value, never
matched by policy). This is the only legacy account that crosses
tenants for ops support.

---

## Open questions for client (all CLOSED 2026-04-28)

1. ~~GCP Vertex region constraint?~~ → Resolved: **no region constraint**.
   Keep `asia-northeast3` for A1 enrichment.
2. ~~Cost-cap UX hard 429 or record+warn?~~ → Resolved: **(a) hard 429**.
   Current implementation is correct.
3. ~~Multi-tenancy required or defer Phase 3?~~ → Resolved: **REQUIRED**
   for PoC. Sub-decisions Q3.1=c (per-user), Q3.2=a (admin manual),
   Q3.3=a (PLATFORM_ADMIN bypass), Q3.4=b (UAT demo 2 tenants). Drives
   P2-S6.5 sprint above.
4. ~~SSO required?~~ → Resolved: **defer Phase 3**. PoC keeps JWT +
   local accounts. SAML/OIDC integration is a separate ~10-day P3-S2
   sprint after PoC.

---

> Status as of 2026-09-15: P2-S1 + P2-S2 + P2-S3 + P2-S4 + P2-S5
> complete. P2-S6 (second UAT + perf + cutover + senior-eng review)
> is the last plan item. No client communication has gone out re
> Phase 2 — internal proposal only. Multi-tenancy enablement
> (open question #3) and SSO scope (open question #4) still need
> a client decision before P2-S6 kickoff.
