# BẢN ĐẶC TẢ THỰC THI DỰ ÁN
## NOVA AI-Powered Test Workflow PoC — Execution Plan v1.0

**Ngày lập:** 2026-04-24
**Prepared by:** AI Technical Advisor for HaNN54@fpt.com
**Client:** SK AX (SKT NOVA) — NOVA개발3팀
**Delivery window:** 2026-05-01 → 2026-06-30 (8 tuần) + Sprint 0 (2026-04-28 → 2026-04-30)
**Status:** Draft — awaiting approval before execution

---

## 0. Executive Summary

Xây dựng một PoC **AI-assisted test workflow platform** trong 2 tháng, chứng minh pipeline E2E: **Source Code → AI Scenarios → AI Test Cases → AI Playwright JSON → Execute → Results → AI Code Fix**. Stack lai (Java BE + Python AI service + Vite React FE + Node.js Playwright runner), LLM tiered theo agent để tối ưu cost, 5 sprint (Sprint 0-4), commit baseline MUST-HAVE (29/61 US), demo Korean cuối tháng 6.

Bản đặc tả này tổng hợp:
- SOW gốc của SK AX
- [nova_ai_product_blueprint 1.md](nova_ai_product_blueprint%201.md) — solution architecture
- [NOVA_WBS 1.md](NOVA_WBS%201.md) — Agile backlog 8 Epics, 61 user stories
- 4 flowchart WhatsApp (2026-04-24)
- Tech optimization recommendations (hybrid backend, tiered LLM, Vite FE)

---

## 1. Mục tiêu & Thước đo thành công

### 1.1. Mục tiêu (giữ nguyên SOW)
> *"Validate a continuous flow of auto-generate → run → result review → improvement suggestions."*

### 1.2. Thước đo nghiệm thu PoC

| Tiêu chí | Target | Cách đo |
|---|---|---|
| E2E pipeline chạy thông | 100% | Demo "Generate & Run Full Pipeline" với sample SK repo, 5 stage đều COMPLETED |
| Scenario generation chất lượng | ≥ 70% scenario "Useful" theo QA | Golden dataset 20 scenarios, QA rate Useful/Partially/Useless |
| Playwright JSON tỷ lệ run được | ≥ 80% | Trên 50 test case mẫu, bao nhiêu generate ra JSON execute thành công stage |
| A4 fix suggestion chất lượng | ≥ 50% "Actionable" | Dev rate suggested diff |
| Pipeline p95 duration | ≤ 10 phút | Single "Run Full Pipeline" trên 20 file source |
| LLM cost/pipeline run | ≤ $2 USD | Audit table |

### 1.3. Phạm vi không làm trong PoC

- Live Git webhook integration (PoC dùng ZIP upload)
- Production-grade auth (SSO, SAML) — chỉ local JWT
- Multi-tenant / organization management
- Auto-commit AI fix (client đã quyết định: Assistant role only)
- Tất cả NICE-TO-HAVE trong WBS (26 stories) — để Phase 2

---

## 2. Tech Stack Cuối — Phương Án Tối Ưu

### 2.1. Backend API Service
- **Java 17** + **Spring Boot 3.3+**
- **Spring AI 1.0** (thay cho LangChain4j — chính chủ Spring)
- **Flyway** migrations (không Liquibase)
- **springdoc-openapi** để generate OpenAPI 3.1 spec
- **HikariCP** connection pool
- **Spring Security** + **JWT** (stateless)
- **Spring WebFlux** cho SSE stream (pipeline progress)

### 2.2. AI Agent Service *(mới, tách riêng)*
- **Python 3.12** + **FastAPI**
- **LangGraph** — orchestrate multi-agent flow A1→A2→A3→A4
- **DSPy** — prompt optimization + eval
- **LlamaIndex** — code indexing & retrieval cho A1
- **Pydantic v2** — structured output schema
- **Tree-sitter** (qua `tree-sitter-languages`) — parse Java + TypeScript AST
- Giao tiếp với BE: HTTP + **SSE** (progress stream)

### 2.3. Frontend
- **React 18** + **TypeScript 5**
- **Vite 5** (bỏ Umi.js)
- **Ant Design 5** plain (bỏ Pro layout, tự build)
- **Monaco Editor** (JSON viewer F3.2, code diff F4.4)
- **react-diff-viewer-continued**
- **TanStack Query** (server state) + **Zustand** (client state)
- **React Router v6**
- **i18next** — hỗ trợ EN / VI / KO

### 2.4. Test Runner Service
- **Node.js 20** + **TypeScript**
- **Playwright 1.50+** + **Playwright Test runner**
- Docker image: `mcr.microsoft.com/playwright:v1.50.0-noble`
- **MinIO** (S3-compatible) cho artifacts (screenshots, video, trace)

### 2.5. Infrastructure
- **PostgreSQL 16** + **pgvector** extension (cho A1 code embedding)
- **Redis 7** — chỉ dùng cho: LLM response cache + Runner pub/sub
- **Job queue:** PostgreSQL table + `SELECT ... FOR UPDATE SKIP LOCKED` (không Redis queue)
- **MinIO** — artifact storage
- **Docker Compose** cho dev + single-host deploy PoC

### 2.6. LLM — Tiered Strategy

| Agent | Model | Nhiệm vụ | Est cost/call |
|---|---|---|---|
| **A1** Code Analyzer | **Google Gemini 2.5 Pro** | Context 2M tokens — nhét source + spec, output code map | ~$0.30 |
| **A2** Scenario + Test Case Gen | **Anthropic Claude Sonnet 4.6** | Structured JSON, code-aware, quality cao | ~$0.80 |
| **A3** Playwright JSON Gen | **Claude Sonnet 4.6** | Structured output strict schema | ~$0.40 |
| **A4** Code Fix Suggestion | **Claude Haiku 4.5** | Task ngắn, rẻ, nhanh | ~$0.05 |

Abstraction: LangGraph LLM factory, config provider per-agent trong `.env`. Đổi model không cần rebuild.

### 2.7. Observability & Evaluation
- **OpenTelemetry** SDK ở cả BE Java, AI Python, Runner Node
- **Grafana + Loki** (logs) + **Tempo** (traces) — single Grafana stack
- **Promptfoo** — prompt regression test cho A1-A4
- `llm_audit` table — log mọi LLM call (agent, tokens, cost, cache hit)
- Correlation ID `run_id` xuyên suốt pipeline

---

## 3. Kiến Trúc Hệ Thống

### 3.1. Sơ đồ tổng thể

```
┌─────────────────────────────────────────────────────────────────┐
│                       Frontend (Vite + React)                    │
│   F1 Scenarios · F2 TestCases · F3 Playwright · F4 Results      │
└────────────────────────────┬────────────────────────────────────┘
                             │ REST + SSE
                             ▼
┌─────────────────────────────────────────────────────────────────┐
│              Backend API (Spring Boot 3 + Java 17)               │
│  Auth · User · Scenario · TestCase · Playwright · Result · Admin │
│              OpenAPI 3.1 ─ springdoc ─ JWT ─ Flyway              │
└──────┬──────────────────────┬──────────────────┬────────────────┘
       │                      │                  │
       │ HTTP+SSE             │ SQL              │ Redis pub/sub
       ▼                      ▼                  ▼
┌──────────────┐   ┌──────────────────┐   ┌────────────────────┐
│  AI Agent    │   │   PostgreSQL 16  │   │   Redis 7 (cache)  │
│  Service     │   │   + pgvector     │   │                    │
│  (Python)    │   └──────────────────┘   └────────────────────┘
│              │                                     ▲
│  LangGraph   │                                     │
│  DSPy        │                                     │
│  LlamaIndex  │                              pub/sub│
│              │                                     │
│  A1 A2 A3 A4 │   ┌──────────────────┐              │
└─┬────┬────┬──┘   │   MinIO (S3)     │              │
  │    │    │      │ screenshots/video│              │
  │    │    │      └──────────────────┘              │
  │    │    │              ▲                         │
  │    │    │              │                         │
  │    │    │      ┌───────┴──────────────┐          │
  │    │    └─────▶│  Playwright Runner   │──────────┘
  │    │           │  (Node.js 20)        │
  │    │           │  JSON → .spec.ts     │
  │    │           │  Chromium headless   │
  │    │           └──────────────────────┘
  │    │
  ▼    ▼
┌──────────────────────────────────────────┐
│   LLM Providers (abstracted per-agent)    │
│   Gemini 2.5 Pro · Claude 4.6 · Haiku 4.5│
└──────────────────────────────────────────┘
```

### 3.2. AI Agent Service — chi tiết LangGraph

```
┌────────────────────────── LangGraph Orchestrator ───────────────────────┐
│                                                                          │
│   [Source ZIP] → A1 Node ────────┐                                      │
│                     │            │                                      │
│                     │ code_map   │                                      │
│                     ▼            │                                      │
│                   A2 Node ───────┤                                      │
│                     │            │     [State: ScenarioList,            │
│                     │ scenarios  │      TestCaseList, run_id,           │
│                     │            │      errors, cost_total]             │
│                     ▼            │                                      │
│                   A2' Node ──────┤                                      │
│                     │            │                                      │
│                     │ testcases  │                                      │
│                     ▼            │                                      │
│                   A3 Node ───────┤                                      │
│                     │            │                                      │
│                     │ json_payload                                      │
│                     ▼            │                                      │
│              [Checkpoint] → BE Runner Dispatch                          │
│                                  │                                      │
│              [Results ← Runner]  │                                      │
│                     │            │                                      │
│                     ▼            │                                      │
│     FAILED? ─Yes─▶ A4 Node ──────┘                                      │
│        │                                                                │
│        No → Done                                                        │
└─────────────────────────────────────────────────────────────────────────┘
```

Mỗi node là 1 step có thể retry độc lập. State persist vào PostgreSQL để retry-from-stage (US-4.12 AC#7).

---

## 4. Các Module Frontend (F1-F4)

### 4.1. F1 — Scenario Management (MUST 4 / SHOULD 1 / NICE 3)

**Screens:**
- `/scenarios` — List + filters (module, status, source, priority, confidence) + `[AI Generate]` button
- `/scenarios/:id` — Detail drawer: source ref, AI priority badge ✦, confidence badge, edit form
- Modal "AI Target Setup" — source path / branch / spec file upload

**Behaviors (từ flowchart ảnh 14.01.18):**
- `[AI Generate]` → modal → `[Start Generate]` → SSE stream progress → Scenario table refresh
- Dedup rule: same `source_path + title_hash` → versioning theo US-1.8
- AI Priority: sparkle ✦ icon + tooltip explain signal

### 4.2. F2 — Test Case Management (MUST 3 / SHOULD 1 / NICE 5)

**Screens:**
- `/testcases` — List grouped by scenario
- `/testcases/:id` — Info panel + inline step editor (add/edit/reorder) + `[Generate Playwright]`

**Behaviors (từ flowchart ảnh 14.01.33):**
- **Chỉ scenario `status = Approved`** mới được sinh test cases — block + warning nếu chưa
- Generated test case mặc định `status = Draft`
- Mở "Manual Steps Viewer" sau khi generate để QA review ngay

### 4.3. F3 — Playwright Management (MUST 7 / SHOULD 1 / NICE 2)

**Screens:**
- `/playwright` — List + `[Generate & Run Full Pipeline]` button ở header
- `/playwright/:id` — Monaco JSON editor + `[Dispatch to Runner]` + Execution log panel (SSE)
- Modal "Configure Test Execution" — Silent/Recorded mode, browser, viewport, timeout
- Modal "Run Full Pipeline" — source scope, branch, run mode

**Behaviors (từ flowcharts ảnh 14.01.26 + 14.01.42):**
- `[Dispatch to Runner]` → pre-flight modal → backend creates TestExecution → queue → Runner picks → status streaming
- `[Generate & Run Full Pipeline]` (US-4.12) → 5 stages: A1 → A2 → A2' → A3 → Execute → Collect → auto A4 if FAIL
- Stage failure → retry-from-stage / retry-full / dismiss

### 4.4. F4 — Result Review (MUST 4 / NICE 4)

**Screens:**
- `/dashboard` — Pass/Fail/Skip summary + trend + recent failures
- `/results/:id` — Failure detail: failed step, error, screenshot, log, A4 suggestion diff, `[Copy Code]` / `[Download .patch]`

**Behaviors:**
- FAILED → auto-trigger A4 async → UI shows "AI is analyzing..." → diff render khi ready
- Retry A4 button if timeout 30s

---

## 5. AI Agent Detail

### 5.1. Agent A1 — Source Code Analyzer

**Input:** ZIP path (đã extract) + optional spec doc

**Pipeline:**
1. **File filter:** chỉ `.java`, `.tsx`, `.ts`, `.jsx`, `.js`; skip `node_modules`, `build`, `target`, `*.test.*`, `*.spec.*`
2. **AST parse** (Tree-sitter): trích class/function signature, imports, exports, decorators, validation annotations
3. **Dependency graph:** call graph (caller → callee), component tree (React parent → child)
4. **Embedding** (optional, LlamaIndex + pgvector): embed mỗi function summary để A2 có thể retrieve
5. **LLM call** (Gemini 2.5 Pro) với full AST + spec trong 2M context → output **Code Map** JSON

**Output schema (Pydantic):**

```python
class CodeMap(BaseModel):
    modules: list[Module]
    endpoints: list[Endpoint]     # REST API signatures
    components: list[Component]   # React components
    domain_classification: dict[str, list[str]]  # auth/payment/session/business/ui
```

### 5.2. Agent A2 — Scenario + Test Case Generator

**Flow 1 (Scenario):**
- Input: Code Map + target module scope
- Prompt: few-shot với 3 example (happy/edge/negative), Claude structured output JSON mode
- Output: `list[TestScenario]` với AI priority (P0-P3 theo rule US-1.5) + confidence (High/Med/Low US-3.6)
- Validate Pydantic → nếu invalid, retry 1 lần rồi FAILED

**Flow 2 (Test Case):**
- Input: 1 scenario (status=Approved) + related source snippet
- Output: `TestCase` + `list[TestStep]` (action, inputData, expectedResult)

### 5.3. Agent A3 — Playwright JSON Generator

**Input:** TestCase + TestSteps + target app URL + page structure hint (nếu có)

**Logic:**
1. Map abstract step → Playwright action: `goto/fill/click/assert_*`
2. Selector resolution chain: `data-testid → role+name → aria-label → visible text → css → xpath`
3. Validate against Playwright JSON Schema v0.1 (xem §7)
4. Nếu schema fail → 1 retry với error context, rồi FAILED

**Output:** `PlaywrightTest.jsonContent` đúng schema v0.1

### 5.4. Agent A4 — Code Fix Suggestion

**Trigger:** Auto khi TestResult.status = FAILED (không trigger cho PASSED/SKIPPED)

**Input:** TestResult + error + source file + test case expected

**Logic:**
1. Classify failure: assertion / runtime / timeout / selector-not-found
2. Locate relevant source (file:line) qua stack trace
3. LLM (Haiku 4.5): "Given failure + source, suggest minimal fix"
4. Output: original code block + suggested diff + natural language explanation

**Timeout:** 30s, nếu fail → UI hiển thị `[↺ Retry Analysis]`

---

## 6. Data Model

Giữ schema trong blueprint §III + thêm bảng cho observability:

**Core tables** (giữ từ blueprint):
- `test_scenarios`, `test_cases`, `test_steps`, `playwright_tests`, `test_executions`, `test_results`, `code_fix_suggestions`, `users`

**Mới thêm (đề xuất):**
- `pipeline_runs` (run_id, status, stage, started_at, finished_at, triggered_by, source_zip_ref, user_action_id)
- `pipeline_stage_logs` (run_id, stage, status, started_at, finished_at, error_detail)
- `user_actions` (id, user_id, action_type, entity_type, entity_id, pipeline_run_id, status, tokens_*, cost_*, ...) — **xem §9.3.3**
- `llm_audit` (id, user_action_id, run_id, stage_name, agent_name, model, input_tokens, output_tokens, cost_usd, cached_hit, created_at)
- `llm_cache` (cache_key SHA256, response_json, ttl_expires_at, created_at)
- `daily_usage_summary` (materialized view: user_id, date, action_type → SUM tokens/cost)
- `source_code_uploads` (id, filename, file_size, extracted_path, uploaded_at, uploaded_by)
- `audit_logs` (id, user_id, action, entity_type, entity_id, before_value, after_value, ip, created_at)

**pgvector tables (nếu dùng RAG):**
- `code_embeddings` (id, file_path, function_name, summary, embedding vector(1536))

---

## 7. Playwright JSON Schema v0.1 (Contract Lock)

Đây là **contract bắt buộc** giữa A3 và Runner. Lock trước Sprint 0.

```json
{
  "$schema": "https://json-schema.org/draft/2020-12/schema",
  "type": "object",
  "required": ["testSuite", "baseUrl", "tests"],
  "properties": {
    "testSuite": { "type": "string", "minLength": 1 },
    "baseUrl": { "type": "string", "format": "uri" },
    "timeout": { "type": "integer", "default": 30000 },
    "viewport": {
      "type": "object",
      "properties": {
        "width": { "type": "integer", "default": 1280 },
        "height": { "type": "integer", "default": 720 }
      }
    },
    "tests": {
      "type": "array",
      "items": { "$ref": "#/$defs/Test" }
    }
  },
  "$defs": {
    "Test": {
      "type": "object",
      "required": ["name", "steps"],
      "properties": {
        "name": { "type": "string" },
        "description": { "type": "string" },
        "steps": { "type": "array", "items": { "$ref": "#/$defs/Step" } }
      }
    },
    "Step": {
      "type": "object",
      "required": ["action"],
      "properties": {
        "action": {
          "enum": [
            "goto", "click", "fill", "select", "check", "uncheck",
            "hover", "press", "wait",
            "assert_url", "assert_visible", "assert_text", "assert_value",
            "assert_count", "screenshot"
          ]
        },
        "selector": { "type": "string" },
        "selectorStrategy": {
          "enum": ["testid", "role", "label", "text", "css", "xpath"],
          "default": "testid"
        },
        "value": { "type": "string" },
        "target": { "type": "string" },
        "expected": {},
        "timeout": { "type": "integer" }
      }
    }
  }
}
```

Schema này là v0.1 — Sprint 0 lock, mọi thay đổi sau phải bump version + migration.

---

## 8. API Contract (BE ↔ FE)

**Approach:** Spring Boot generate OpenAPI 3.1 → FE `openapi-typescript` generate client.

**Nhóm endpoint chính:**

```
POST   /api/auth/login
GET    /api/auth/me

POST   /api/source/upload           (multipart ZIP)
GET    /api/source/current

POST   /api/scenarios/generate      (returns run_id, SSE /events/:run_id)
GET    /api/scenarios?filter=...
GET    /api/scenarios/:id
PATCH  /api/scenarios/:id
PATCH  /api/scenarios/:id/status

POST   /api/testcases/generate      (from scenario_id)
GET    /api/testcases?scenarioId=...
PATCH  /api/testcases/:id
PATCH  /api/testcases/:id/steps

POST   /api/playwright/generate     (from testcase_id)
GET    /api/playwright/:id
PATCH  /api/playwright/:id          (edit JSON)
POST   /api/playwright/:id/execute  (payload: mode, browser, viewport)
POST   /api/pipeline/run-full       (payload: source_scope, branch, mode)

GET    /api/results?filter=...
GET    /api/results/:id
POST   /api/results/:id/fix-suggestion      (manual retry A4)
PATCH  /api/results/:id/review              (accept/reject fix)

GET    /api/settings/llm
PATCH  /api/settings/llm
GET    /api/settings/runner
PATCH  /api/settings/runner

SSE    /api/events/:run_id          (pipeline progress stream)
```

---

## 9. LLM Cost Control & Token Tracking per User Action

### 9.1. Hard caps
- Mỗi agent call: max 8k output tokens
- Mỗi pipeline run: max $2 USD → alert + pause
- Mỗi user/ngày: max $20 → block

### 9.2. Caching
- Cache key: `SHA256(agent + model + prompt_version + input_hash)`
- TTL: 24h cho A1, 12h cho A2-A3, 0 cho A4 (mỗi lỗi khác nhau)
- Store trong Redis (hot) + PostgreSQL `llm_cache` (cold)

### 9.3. Token Tracking per User Action *(tính năng bổ sung theo yêu cầu)*

**Mục đích:** User thấy rõ mỗi thao tác tốn bao nhiêu token & USD để tự tối ưu hành vi và cho team data để optimize prompt sau này.

#### 9.3.1. Khái niệm hierarchy

```
User Action (1)
    │  (VD: "Generate Scenarios from source X")
    │
    ├── Pipeline Run (0..1)       — nếu action kick off 1 pipeline
    │       │
    │       ├── Stage 1 A1 ──→ LLM Call 1, 2, 3 (cached or live)
    │       ├── Stage 2 A2 ──→ LLM Call 4, 5
    │       └── ...
    │
    └── LLM Call (direct)         — nếu action gọi LLM trực tiếp (VD: A4 retry)
```

Mọi LLM call đều tag back về `user_action_id`. User có thể drill down từ action → LLM calls.

#### 9.3.2. Action types được track

| Action Type | Trigger | Scope token đếm |
|---|---|---|
| `SCENARIO_GENERATE` | Click [AI Generate] ở F1 | A1 + A2 scenario |
| `TESTCASE_GENERATE` | Click [Generate from Scenario] ở F2 | A2 testcase |
| `PLAYWRIGHT_GENERATE` | Click [AI Generate Playwright] ở F3 | A3 |
| `PIPELINE_RUN_FULL` | Click [Generate & Run Full Pipeline] | A1 + A2 + A2' + A3 + A4 (nếu fail) |
| `FIX_SUGGESTION_RETRY` | Click [↺ Retry Analysis] ở F4 | A4 |
| `FIX_SUGGESTION_AUTO` | Auto-trigger khi test FAIL | A4 |
| `DISPATCH_TO_RUNNER` | Click [Dispatch] ở F3 | 0 LLM (execution only) — vẫn track để có timeline đầy đủ |

#### 9.3.3. Data model

```sql
CREATE TABLE user_actions (
  id              UUID PRIMARY KEY,
  user_id         UUID NOT NULL REFERENCES users(id),
  action_type     VARCHAR(50) NOT NULL,
  entity_type     VARCHAR(50),              -- scenario/testcase/playwright/result
  entity_id       UUID,
  pipeline_run_id UUID REFERENCES pipeline_runs(id),
  status          VARCHAR(20) NOT NULL,     -- RUNNING/COMPLETED/FAILED/CANCELLED
  started_at      TIMESTAMPTZ NOT NULL,
  finished_at     TIMESTAMPTZ,
  duration_ms     BIGINT,
  tokens_input    BIGINT NOT NULL DEFAULT 0,
  tokens_output   BIGINT NOT NULL DEFAULT 0,
  tokens_cached   BIGINT NOT NULL DEFAULT 0,  -- tokens saved via cache hit
  cost_usd        NUMERIC(10,6) NOT NULL DEFAULT 0,
  cost_saved_usd  NUMERIC(10,6) NOT NULL DEFAULT 0,  -- from cache
  error_message   TEXT,
  client_ip       INET,
  user_agent      TEXT,
  created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_user_actions_user_started ON user_actions(user_id, started_at DESC);
CREATE INDEX idx_user_actions_type_started ON user_actions(action_type, started_at DESC);

-- llm_audit now FK back to user_action
ALTER TABLE llm_audit
  ADD COLUMN user_action_id UUID REFERENCES user_actions(id),
  ADD COLUMN stage_name     VARCHAR(50);     -- A1/A2/A3/A4/A2_testcase
CREATE INDEX idx_llm_audit_user_action ON llm_audit(user_action_id);
```

#### 9.3.4. API endpoints

```
# Summary cho user đang login
GET /api/usage/me/summary?period=today|week|month|custom&from=&to=
  → {
      period: { from, to },
      totalActions: 42,
      totalTokensInput: 125000,
      totalTokensOutput: 48000,
      totalCostUsd: 3.24,
      totalSavedUsd: 1.10,          # from cache hits
      cacheHitRate: 0.34,
      breakdownByAction: [
        { actionType: "PIPELINE_RUN_FULL", count: 5, cost: 2.10 },
        { actionType: "SCENARIO_GENERATE", count: 12, cost: 0.80 },
        ...
      ],
      breakdownByAgent: [
        { agent: "A1", tokensIn: ..., tokensOut: ..., cost: ... },
        ...
      ]
    }

# Danh sách action gần đây
GET /api/usage/me/actions?limit=50&offset=0
  → list of UserAction records

# Drill-down 1 action → list LLM calls bên dưới
GET /api/usage/action/{id}
  → {
      action: UserAction,
      llmCalls: [ { stage, model, tokensIn, tokensOut, cost, cachedHit, createdAt }, ... ]
    }

# Export CSV để offline analysis
GET /api/usage/me/export?period=month&format=csv
  → CSV download

# Admin-only: toàn team
GET /api/admin/usage/users?period=month
  → list of per-user aggregates
```

#### 9.3.5. Frontend UI

**(a) Header widget (visible mọi page):**
```
┌──────────────────────────────┐
│ 🪙 Today: 12,450 tok · $0.34 │   ← click → /settings/usage
└──────────────────────────────┘
```

**(b) Action completion toast:**
Sau mỗi action hoàn tất, Ant Design `notification` hiển thị:
```
✓ Scenario generated successfully
  Used 3,240 tokens · $0.12 · saved $0.08 from cache
  [ View breakdown → ]
```

**(c) Settings → Usage page (`/settings/usage`):**
- Date range picker (Today / 7d / 30d / Custom)
- 4 summary cards: Total Actions · Total Tokens · Total Cost · Cache Savings
- Stacked bar chart: cost theo ngày, stack theo action_type
- Bảng action history (sortable, paginated) — mỗi row có expand drill-down LLM calls
- `[Export CSV]` button

**(d) Pipeline Run progress stepper:**
Trong lúc chạy pipeline, mỗi stage hiển thị real-time token counter:
```
[✓] A1 Code Analysis      · 8,200 tok · $0.06
[✓] A2 Scenario Gen       · 4,100 tok · $0.18
[⏳] A2 Test Case Gen     · 2,340 tok · $0.10 (running...)
[ ] A3 Playwright Gen
[ ] Execute
```

**(e) Pre-flight modal warning:**
Trước khi click `[Start Generate]` / `[Run Full Pipeline]`, hiển thị:
```
ℹ️ Estimated cost: $0.80 – $1.40
   Your daily budget remaining: $16.20 / $20.00
   [Cancel]  [Proceed]
```

#### 9.3.6. Implementation flow

1. **BE middleware** (`ActionTrackingInterceptor`): intercept mọi POST tới `/api/*/generate`, `/api/pipeline/run-full`, `/api/results/:id/fix-suggestion` → tạo `user_action` record, attach `user_action_id` vào request context
2. **Propagate `user_action_id`** qua HTTP header `X-User-Action-ID` khi BE gọi Python AI service
3. **Python AI service**: mọi LLM call log vào `llm_audit` với `user_action_id` từ header
4. **On action complete**: BE aggregate từ `llm_audit` SUM(tokens, cost) → update `user_actions` row → SSE event → FE notification
5. **Daily aggregation job** (Spring `@Scheduled`): rollup vào materialized view `daily_usage_summary` để query nhanh

#### 9.3.7. Retention & Privacy

- `user_actions`: giữ 180 ngày (PoC đủ)
- `llm_audit`: giữ 90 ngày (raw log lớn)
- Không log prompt content trong audit table (chỉ metadata) — prompt đầy đủ chỉ ở Promptfoo dataset
- User chỉ thấy usage của mình; Admin thấy all

### 9.4. Grafana dashboard
- Panel: LLM spend/day, /agent, /user, /action_type
- Token breakdown input vs output
- Cache hit rate
- P95 action duration theo action_type
- Top 10 most expensive actions last 7d

---

## 10. Sprint Plan — REVISED

### Sprint 0 (2026-04-28 → 2026-04-30) — Bootstrap *(mới thêm)*

| Ngày | Deliverable | Owner | Status |
|---|---|---|---|
| 2026-04-28 | Monorepo setup: `/backend`, `/ai-agents`, `/frontend`, `/runner`, `/infra` · Dockerfile mỗi service · docker-compose.yml dev | Dev Lead | ✅ DONE 2026-04-24 |
| 2026-04-29 | CI pipeline (**GitHub Actions**, path-filtered per service) · Flyway V1 baseline (16 tables + materialized view) · OpenAPI via springdoc | Dev Lead | ✅ DONE 2026-04-24 |
| 2026-04-30 | Lock Playwright JSON Schema v0.1 · LLM **mock provider + fixtures** (Sprint 1 unblocking) · A1 spike deferred pending sample repo from SK | Tech Lead + BA | ✅ DONE 2026-04-24 |

**Sprint 0 notes (2026-04-24):**
- CI/CD: **GitHub Actions** chosen. Workflows: `backend.yml`, `ai-agents.yml`, `frontend.yml`, `runner.yml`, `docs.yml`.
- LLM keys: **deferred to Sprint 2**. Sprint 1 uses `LLM_MOCK_MODE=true` with fixtures in `ai-agents/src/nova_agents/mocks/fixtures/`. Token tracking audit still fires (with `cost_usd=0`) so §9.3 plumbing can be validated end-to-end.
- SK change request emails: **not sent per user decision 2026-04-24**. Team proceeds on optimized stack internally.

### Sprint 1 (2026-05-01 → 2026-05-14) — Platform Foundation
- **EPIC 7** (Platform Config): US-7.1 Auth, US-7.2 Navigation, US-7.3 ZIP Upload, US-7.4 LLM Config, US-7.6 Runner Config *(5 MUST)*
- **EPIC 1** skeleton: US-1.1 List, US-1.3 Edit, US-1.6 Detail *(3 MUST)*
- **EPIC 2** skeleton: US-2.1 List *(1 MUST)*
- **A1 prototype** chạy song song — đảm bảo A2 không bị block sprint sau
- **Deliverable:** login + upload ZIP + scenario list skeleton chạy được

### Sprint 2 (2026-05-15 → 2026-05-31) — Generation Pipeline
- **EPIC 3** AI: US-3.1 A1 full, US-3.3 Happy Path A2, US-3.5 Schema validation *(3 MUST)*
- **EPIC 1** hoàn thiện: US-1.5 AI Generate *(1 MUST)* + US-1.7 Status workflow *(SHOULD)*
- **EPIC 2**: US-2.2 AI gen test case, US-2.4 Edit *(2 MUST)* + US-2.5 inline editor *(SHOULD)*
- **Deliverable:** Upload ZIP → sinh scenarios → approve → sinh test cases

### Sprint 3 (2026-06-01 → 2026-06-15) — Execution
- **EPIC 4**: US-4.1 A3 gen, US-4.2 view JSON, US-4.3 edit, US-4.4 dispatch, US-4.7 screenshot, US-4.10 env config, US-4.11 JSON→script, US-4.12 Full Pipeline *(8 MUST)*
- **EPIC 5** start: US-5.1 dashboard, US-5.2 recent failures, US-5.3 drilldown *(3 MUST)*
- **Internal Dogfood Checkpoint (2026-06-13):** Team tự demo full pipeline trên PetClinic sample

### Sprint 4 (2026-06-16 → 2026-06-30) — AI Fix + UAT
- Tuần 1 (2026-06-16 → 2026-06-22): **EPIC 6** US-6.1 auto-trigger, US-6.2 diff view, US-6.3 explanation *(3 MUST)* + US-6.5 copy code *(SHOULD)*
- Tuần 2 (2026-06-23 → 2026-06-30): **Code freeze** + bug fix + Korean demo script + UAT rehearsal + hand-off docs

---

## 11. Project Structure

```
nova-ai-testing-agent/
├── backend/                    (Java Spring Boot)
│   ├── src/main/java/com/fpt/nova/
│   │   ├── auth/
│   │   ├── scenario/
│   │   ├── testcase/
│   │   ├── playwright/
│   │   ├── result/
│   │   ├── pipeline/          (orchestration)
│   │   ├── source/            (ZIP upload)
│   │   ├── settings/
│   │   └── common/
│   ├── src/main/resources/
│   │   ├── application.yml
│   │   └── db/migration/      (Flyway)
│   └── pom.xml
│
├── ai-agents/                  (Python FastAPI)
│   ├── src/nova_agents/
│   │   ├── graph/             (LangGraph)
│   │   ├── agents/
│   │   │   ├── a1_analyzer.py
│   │   │   ├── a2_generator.py
│   │   │   ├── a3_playwright.py
│   │   │   └── a4_fix.py
│   │   ├── llm/               (provider abstraction)
│   │   ├── parsers/           (tree-sitter wrappers)
│   │   ├── prompts/           (versioned *.md)
│   │   ├── schemas/           (Pydantic)
│   │   └── api.py
│   ├── tests/
│   ├── prompts_eval/          (Promptfoo)
│   └── pyproject.toml
│
├── frontend/                   (Vite + React)
│   ├── src/
│   │   ├── pages/
│   │   ├── components/
│   │   ├── api/               (generated from OpenAPI)
│   │   ├── stores/            (Zustand)
│   │   ├── hooks/
│   │   └── i18n/
│   ├── index.html
│   └── package.json
│
├── runner/                     (Node.js Playwright)
│   ├── src/
│   │   ├── converter.ts       (JSON → .spec.ts)
│   │   ├── executor.ts
│   │   └── index.ts
│   └── package.json
│
├── infra/
│   ├── docker-compose.yml
│   ├── docker-compose.prod.yml
│   └── grafana/
│       └── dashboards/
│
├── docs/
│   ├── architecture.md
│   ├── api.md
│   ├── playwright-json-schema-v0.1.json
│   └── demo-script.ko.md
│
├── .github/workflows/
├── CLAUDE.md                   (đã có)
├── README.md
└── NOVA_EXECUTION_PLAN.md      (file này)
```

---

## 12. Security Baseline

| Risk | Mitigation |
|---|---|
| Zip bomb / path traversal | Max uncompressed 500MB, reject nested > 10 depth, path normalize check |
| Secret trong source upload | Regex scan trước khi feed LLM: AWS key, private key blocks, `.env` patterns — warn user |
| LLM API key plaintext | Spring Config encryption với master key từ env var |
| Uploaded source leak via LLM | Log prompt size, redact literals trong Promptfoo eval |
| JWT theft | Short TTL 30 min + refresh token, httpOnly cookie |
| User auth | bcrypt cost 12, rate limit login 5/min |

---

## 13. Risk Register — Updated

| ID | Risk | Mitigation |
|---|---|---|
| R1 | Input quality kém | Request sample repo SK từ 2026-04-24, quality gate cho input |
| R2 | Playwright selector flaky | Fallback chain 6 strategy + Claude vision fallback nếu fail 2x |
| R3 | LLM output inconsistent | Temperature 0.2, Pydantic validation, retry 1 lần |
| R4 | 2 tháng quá ngắn | MUST-HAVE baseline, Sprint 0 bootstrap, dogfood checkpoint |
| R5 | Playwright JSON format mismatch | Lock v0.1 Sprint 0, schema validation ở A3 output |
| **R6 (mới)** | LLM cost vượt budget | Hard cap $2/run, caching, Grafana alert |
| **R7 (mới)** | Python AI service thêm ops burden | Docker Compose unify, single-host deploy |
| **R8 (mới)** | Gemini API không available ở Korea | Verify Vertex AI Seoul region trước Sprint 2 |
| **R9 (mới)** | Team chưa có Python/LangGraph expertise | Dedicated 1 dev AI agent, train 2 ngày Sprint 0 |

---

## 14. Change Requests cần gửi SK trước 2026-05-01

**Email duy nhất, 3 mục:**

1. **AI Agent layer** implemented as **Python FastAPI microservice** (option 2 trong SOW). Core backend vẫn Java Spring Boot như SOW. *Ecosystem maturity reason.*
2. **LLM provider selection:** Tiered — Gemini 2.5 Pro (A1) + Claude Sonnet 4.6 (A2, A3) + Claude Haiku 4.5 (A4). Cost estimate đính kèm: ~$350/tháng cho 500 pipeline runs.
3. **Frontend:** Ant Design plain + Vite (thay Ant Design Pro/Umi). UI Ant Design như SOW, chỉ đổi build tool internal.

**Không cần notify SK:** Flyway, Spring AI, Monaco, MinIO, pgvector, Postgres queue, OpenTelemetry — đều là technical detail.

---

## 15. Deliverables Cuối Cùng (cho UAT 2026-06-30)

1. **Working PoC instance** chạy trên server SK (single-host Docker Compose)
2. **Demo video** 10 phút (Korean narration): E2E pipeline từ upload ZIP đến fix suggestion
3. **Demo script** `docs/demo-script.ko.md`
4. **Admin/user guide** (Korean) — PDF
5. **API documentation** — OpenAPI UI host sẵn
6. **Source code** (git repo handed over)
7. **Operational runbook**: deploy, backup, restore, LLM key rotation
8. **Phase 2 roadmap** — 26 NICE-TO-HAVE mapped, effort estimate mới

---

## 16. Quyết Định Của Bạn — Checklist

Trước khi bắt đầu execute, cần confirm:

- [ ] **Sprint 0** thêm vào (2026-04-28 → 2026-04-30) — OK?
- [ ] **Hybrid backend** (Java + Python AI service) — OK gửi change request SK?
- [ ] **LLM tiered** (Gemini + Claude mix) — OK gửi change request?
- [ ] **Vite + Ant Design plain** (bỏ Pro/Umi) — OK?
- [ ] **Playwright JSON Schema v0.1** đã đề xuất ở §7 — đồng ý lock?
- [ ] **Project structure** ở §11 — OK?
- [ ] **Monorepo** (1 repo 4 service) thay vì multi-repo — OK?
- [ ] **CI/CD:** GitHub Actions — OK? Hay SK có yêu cầu GitLab/Jenkins?
- [ ] **Hosting:** single-host Docker Compose trên server SK cung cấp — OK?
- [ ] **MUST-HAVE baseline 29 stories**, commit chính thức — OK?
- [ ] **Budget LLM** ~$350/tháng (có thể spike đến $800 sprint test heavy) — OK?

**Items cần cung cấp:**
- [ ] LLM API keys: Anthropic + Google Vertex (hoặc approve mock trong Sprint 1)
- [ ] SK contact để gửi change request (email PM)
- [ ] SK sample source code + spec doc (gửi request 2026-04-24)
- [ ] Server SK cho deploy (spec: min 8 vCPU, 16GB RAM, 100GB disk, Docker support)
- [ ] Korean reviewer cho demo script (Sprint 4)

---

## 17. Next Steps Sau Khi Approve

1. Update `CLAUDE.md` để phản ánh stack mới (Java + Python hybrid, Vite FE, tiered LLM)
2. Viết draft email Change Request cho SK (English + Korean phiên bản)
3. Start Sprint 0 ngày 2026-04-28:
   - Bootstrap monorepo
   - Dockerfile 4 service
   - Flyway baseline
   - Playwright JSON Schema v0.1 formal file
   - OpenAPI skeleton
4. Ngày 2026-05-01 Sprint 1 bắt đầu per §10
