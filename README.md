# NOVA AI-Powered Test Workflow PoC

AI-assisted test automation platform. Upload source code → AI generates scenarios → AI generates test cases → AI generates Playwright JSON → execute → review results → AI suggests code fixes on failure.

Delivered by **FPT** to **SK AX (SKT NOVA) — NOVA개발3팀**. T&M engagement, 2026-05-01 → 2026-06-30.

## Authoritative docs

- **[NOVA_EXECUTION_PLAN.md](NOVA_EXECUTION_PLAN.md)** — tech stack, sprint plan, token tracking spec. **Source of truth.**
- [nova_ai_product_blueprint 1.md](nova_ai_product_blueprint%201.md) — solution architecture, data models, screen map.
- [NOVA_WBS 1.md](NOVA_WBS%201.md) — 8 Epics, 61 user stories, BA effort.
- [CLAUDE.md](CLAUDE.md) — guidance for Claude Code sessions.

## Stack at a glance

| Layer | Tech |
|---|---|
| Backend API | Java 17 + Spring Boot 3.3 + Spring AI + Flyway + JWT |
| AI Agent service | Python 3.12 + FastAPI + LangGraph + DSPy + LlamaIndex |
| Frontend | Vite 5 + React 18 + Ant Design 5 + Monaco Editor |
| Runner | Node.js 20 + Playwright 1.50 |
| Database | PostgreSQL 16 + pgvector |
| Cache / PubSub | Redis 7 |
| Artifact storage | MinIO (S3-compatible) |
| LLM | Gemini 2.5 Pro (A1) · Claude Sonnet 4.6 (A2, A3) · Claude Haiku 4.5 (A4) |
| Observability | OpenTelemetry · Grafana · Loki · Tempo · Promptfoo |

See NOVA_EXECUTION_PLAN.md §2 for full rationale.

## Repo layout

```
/backend       Java Spring Boot (REST API, auth, orchestration)
/ai-agents     Python FastAPI (A1 A2 A3 A4 via LangGraph)
/frontend      Vite + React (F1 F2 F3 F4 modules)
/runner        Node.js Playwright (JSON → .spec.ts → execute)
/infra         docker-compose, Grafana dashboards
/docs          Architecture, API, Playwright JSON schema, demo script (KO)
```

## Quickstart — dev

> Requires Docker Desktop with at least 8 GB RAM allocated.

```bash
# 1. Copy env template
cp .env.example .env
# Fill ANTHROPIC_API_KEY, GOOGLE_VERTEX_*, then:

# 2. Bring up dev stack
docker compose -f infra/docker-compose.yml up -d

# 3. Verify
curl http://localhost:8080/actuator/health   # backend
curl http://localhost:8000/health            # ai-agents
curl http://localhost:3000                   # frontend
curl http://localhost:3100/health            # runner
```

## Project status

PoC Phase 1 (Sprint 0–4) and Phase 2 hardening (P2-S1 → P2-S5) are shipped in `main`. Only **P2-S6** (second UAT with `LLM_MOCK_MODE=false`, perf tuning, prod cutover, senior-eng review) is outstanding.

| Sprint | Dates | Scope | Status |
|---|---|---|---|
| **0** | 2026-04-28 → 2026-04-30 | Bootstrap: monorepo, schema lock, scaffolding | ✅ Done |
| 1 | 2026-05-01 → 2026-05-14 | Auth, ZIP upload, Settings, Scenario/TestCase list, A1→A2 mock | ✅ Done |
| 2 | 2026-05-15 → 2026-05-31 | A2 testcase, A3 Playwright JSON, real LLM (Anthropic + Vertex) | ✅ Done |
| 3 | 2026-06-01 → 2026-06-15 | Runner sync execution, dispatch, per-test results, KPI/failures | ✅ Done |
| 4 | 2026-06-16 → 2026-06-30 | A4 code fix flow, Full Pipeline US-4.12, first UAT | ✅ Done |
| **P2-S1** | 2026-07-01 → 2026-07-15 | X-Internal-Secret, Anthropic/Vertex providers, pricing, per-test parsing | ✅ Done |
| **P2-S2** | 2026-07-16 → 2026-07-31 | Cost-cap (Python 429), Tree-sitter A1 (Java), screenshot uniqueness | ✅ Done |
| **P2-S3** | 2026-08-01 → 2026-08-15 | Async dispatch + polling, per-user-day cost cap (Redis), TS/TSX A1 | ✅ Done |
| **P2-S4** | 2026-08-16 → 2026-08-31 | SSE bridge (runner→Redis→BE→FE), Gemini A1 enrichment | ✅ Done |
| **P2-S5** | 2026-09-01 → 2026-09-15 | HttpOnly cookies, PII redaction, RLS scaffold, Grafana, Helm chart | ✅ Done |
| P2-S6 | 2026-09-16 → 2026-09-30 | Second UAT (real LLM), perf tuning, prod cutover, senior-eng review | Planned |

See [docs/phase-2-plan.md](docs/phase-2-plan.md) for per-sprint deliverables and known carry-overs, and [CLAUDE.md](CLAUDE.md) for the architecture invariants new sprints must respect.

## Contact

- **BA lead:** HaNN54@fpt.com (FPT)
- **Client PM:** TBD (SK AX / NOVA개발3팀)
