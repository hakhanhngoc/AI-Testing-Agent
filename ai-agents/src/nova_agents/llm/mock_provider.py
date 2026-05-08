"""Mock LLM provider for Sprint 1 dev + CI.

Behavior:
  - Reads fixture JSON from `nova_agents/mocks/fixtures/<agent>_default.json`
  - Returns deterministic, schema-valid responses
  - Fakes token counts based on prompt length so token tracking can still
    be tested end-to-end (tables, aggregation, UI widgets)
  - Sets cost_usd = 0 and cached_hit = False so real vs mock is clearly
    distinguishable in llm_audit
  - Adds a small fake delay to emulate network latency (configurable)

Usage:
    Set env LLM_MOCK_MODE=true → factory returns MockLlmProvider.
"""

from __future__ import annotations

import asyncio
import hashlib
import json
import time
from pathlib import Path
from typing import Any

from nova_agents.llm.base import LlmProvider, LlmResponse

FIXTURES_DIR = Path(__file__).parent.parent / "mocks" / "fixtures"


class MockLlmProvider(LlmProvider):
    """Returns canned fixture responses keyed by agent name."""

    def __init__(self, fixtures_dir: Path = FIXTURES_DIR, fake_latency_ms: int = 200):
        self.fixtures_dir = fixtures_dir
        self.fake_latency_ms = fake_latency_ms
        self._cache: dict[str, Any] = {}

    def supports_structured_output(self) -> bool:
        return True

    def _load_fixture(self, agent: str) -> Any:
        if agent in self._cache:
            return self._cache[agent]
        # Map agent IDs to fixture files
        #   "A2_scenario" → a2_scenarios_default.json
        #   "A2_testcase" → a2_testcases_default.json
        filename_map = {
            "A1": "a1_code_map_default.json",
            "A2_scenario": "a2_scenarios_default.json",
            "A2_testcase": "a2_testcases_default.json",
            "A3": "a3_playwright_default.json",
            "A4": "a4_fix_default.json",
        }
        filename = filename_map.get(agent)
        if not filename:
            raise ValueError(f"no mock fixture registered for agent '{agent}'")
        fixture_path = self.fixtures_dir / filename
        if not fixture_path.exists():
            raise FileNotFoundError(f"fixture not found: {fixture_path}")
        with fixture_path.open(encoding="utf-8") as f:
            data = json.load(f)
        self._cache[agent] = data
        return data

    async def invoke(
        self,
        *,
        agent: str,
        prompt_version: str,
        system_prompt: str,
        user_prompt: str,
        response_schema: dict | None = None,
        max_output_tokens: int = 4096,
        temperature: float = 0.2,
        user_action_id: str | None = None,
    ) -> LlmResponse:
        start = time.monotonic()
        await asyncio.sleep(self.fake_latency_ms / 1000.0)

        content = self._load_fixture(agent)

        # Deterministic fake token counting:
        #   input_tokens ≈ len(system + user prompt) / 4  (rough LLM heuristic)
        #   output_tokens ≈ len(serialized content) / 4
        input_tokens = max(1, (len(system_prompt) + len(user_prompt)) // 4)
        output_tokens = max(1, len(json.dumps(content)) // 4)

        duration_ms = int((time.monotonic() - start) * 1000)

        # Add a synthetic request ID tied to input so audits are traceable
        req_hash = hashlib.sha256(user_prompt.encode()).hexdigest()[:12]

        return LlmResponse(
            content=content,
            raw_text=json.dumps(content),
            input_tokens=input_tokens,
            output_tokens=output_tokens,
            cached_tokens=0,
            cost_usd=0.0,
            cached_hit=False,
            model=f"mock-{agent.lower()}-{req_hash}",
            provider="mock",
            duration_ms=duration_ms,
        )
