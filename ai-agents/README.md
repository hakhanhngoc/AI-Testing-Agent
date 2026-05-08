# nova-agents

Python 3.12 + FastAPI + LangGraph. Hosts the 4 AI agents (A1-A4) and the full-pipeline orchestrator.

## Local dev

Prerequisites: Python 3.12, [uv](https://github.com/astral-sh/uv).

```bash
uv venv
source .venv/bin/activate    # Windows: .venv\Scripts\activate
uv pip install -e .[dev]

# Run
uv run uvicorn nova_agents.api:app --reload --port 8000

# Test
uv run pytest

# Lint
uv run ruff check .
uv run ruff format --check .
```

## Entry points

- `http://localhost:8000/docs` — OpenAPI UI (Swagger)
- `http://localhost:8000/redoc` — ReDoc
- `http://localhost:8000/health` — health

## Package layout

```
nova_agents/
├── api.py              FastAPI entry — per-agent endpoints + /pipeline/run-full
├── config.py           pydantic-settings from env
├── graph/              LangGraph orchestration (A1→A2→A3→A4 state machine)
├── agents/
│   ├── a1_analyzer.py  Tree-sitter + Gemini 2.5 Pro
│   ├── a2_generator.py Claude Sonnet 4.6 (scenario + testcase)
│   ├── a3_playwright.py Claude Sonnet 4.6 + JSON Schema validation
│   └── a4_fix.py       Claude Haiku 4.5
├── llm/                Provider abstraction (Anthropic, Vertex)
├── parsers/            Tree-sitter wrappers for Java/TS
├── prompts/            Versioned prompt templates (*.md)
├── schemas/            Pydantic output schemas
└── tests/              Pytest
```

## Headers (required)

Every request to `/agents/*` and `/pipeline/*` must include:

```
X-User-Action-ID: <uuid>
```

The backend creates this per user action and expects it echoed back on every LLM call logged to `llm_audit`.

## Mock mode (Sprint 1 default)

Real LLM keys are not yet provisioned. The service defaults to `LLM_MOCK_MODE=true`, which routes every agent call through `MockLlmProvider`. This returns deterministic JSON from `src/nova_agents/mocks/fixtures/` — no API call, no cost.

- Fixture files and replacement workflow: see `src/nova_agents/mocks/README.md`.
- A3 fixture is schema-validated against `docs/playwright-json-schema-v0.1.json` on load.
- `llm_audit` rows are still written in mock mode (with `provider="mock"`, `cost_usd=0`) so token tracking can be developed and tested end-to-end.

Flip `LLM_MOCK_MODE=false` in your `.env` once Anthropic + Vertex keys are in place (Sprint 2 rollover).

## Implementation order (per sprint plan)

- **Sprint 0** (2026-04-28 → 2026-04-30): this scaffold, config loader, health endpoint, LLM factory stub, LangGraph skeleton.
- **Sprint 2**: A1 full implementation, A2 scenario + testcase, schema validation.
- **Sprint 3**: A3 Playwright JSON gen, full pipeline orchestrator with checkpoint/retry.
- **Sprint 4**: A4 fix suggestion, promptfoo eval suite, cost audit tuning.
