# Mock LLM fixtures

These JSON files are returned verbatim by `MockLlmProvider` when
`LLM_MOCK_MODE=true`. They exist so Sprint 1 dev and CI can build the
full request/response plumbing (BE ↔ AI agents ↔ runner) without
consuming real Anthropic / Vertex API quota.

## Files

| File | Used by agent | Shape |
|---|---|---|
| `a1_code_map_default.json` | A1 Source Code Analyzer | `CodeMap` (see NOVA_EXECUTION_PLAN.md §5.1) |
| `a2_scenarios_default.json` | A2 Scenario Generator | `{ scenarios: [...] }` |
| `a2_testcases_default.json` | A2 Test Case Generator | `{ testCases: [{ steps: [...] }] }` |
| `a3_playwright_default.json` | A3 Playwright JSON Generator | Playwright JSON Schema v0.1 — validated on load |
| `a4_fix_default.json` | A4 Code Fix Suggestion | diff + explanation |

All fixtures begin with `"_mock": true` so downstream code / audits can
distinguish real vs mock payloads when debugging.

## Replacing fixtures

To test a specific edge case in Sprint 1:

1. Edit the relevant `*_default.json` in place.
2. Restart the `ai-agents` service (hot-reload picks it up).
3. Trigger the action from the UI.

No schema check at the mock layer for A1/A2/A4 — it's your
responsibility to keep the shape consistent with the Pydantic output
schemas once they're implemented in Sprint 2. A3 IS validated against
`docs/playwright-json-schema-v0.1.json` on load so the contract stays
locked.

## When to retire mock mode

Mock mode is the Sprint 1 default. Once `ANTHROPIC_API_KEY` and
`GOOGLE_VERTEX_*` are provisioned, flip `LLM_MOCK_MODE=false` per
environment and the real `AnthropicProvider` / `VertexProvider` kick in
(implemented Sprint 2).

For cost-sensitive CI runs (PRs from external contributors, nightly
jobs), mock mode stays on permanently — set in `.github/workflows/*`.
