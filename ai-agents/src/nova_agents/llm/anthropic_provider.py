"""Anthropic Claude provider for A2/A3/A4 (Sonnet 4.6 + Haiku 4.5).

Wraps `langchain_anthropic.ChatAnthropic` so the rest of the codebase
keeps using the same `LlmProvider.invoke` interface as MockLlmProvider.

Per-agent model mapping (per NOVA_EXECUTION_PLAN.md §2.6):
    A2_scenario / A2_testcase / A3 -> Sonnet 4.6 (structured generation)
    A4                              -> Haiku 4.5 (cheap diff suggestions)

Output parsing: Claude returns prose by default. We instruct it via
system prompt to emit JSON only and best-effort json.loads the result;
on parse failure we wrap the raw text under a {"_raw": ...} key so the
caller never gets None.
"""

from __future__ import annotations

import json
import time
from typing import Any

import structlog
from langchain_anthropic import ChatAnthropic
from langchain_core.messages import HumanMessage, SystemMessage

from nova_agents.llm.base import LlmProvider, LlmResponse
from nova_agents.llm.cost_guard import get_cost_guard
from nova_agents.llm.pricing import calculate_cost

log = structlog.get_logger()


class AnthropicProvider(LlmProvider):
    """Routes Sonnet vs Haiku per agent. One instance shared across requests."""

    def __init__(
        self,
        api_key: str,
        sonnet_model: str = "claude-sonnet-4-6",
        haiku_model: str = "claude-haiku-4-5-20251001",
        request_timeout_s: int = 120,
    ) -> None:
        if not api_key:
            raise ValueError(
                "AnthropicProvider requires an api_key — set ANTHROPIC_API_KEY"
            )
        self.api_key = api_key
        self.sonnet_model = sonnet_model
        self.haiku_model = haiku_model
        self.request_timeout_s = request_timeout_s

    def supports_structured_output(self) -> bool:
        return True

    def _model_for_agent(self, agent: str) -> str:
        # A4 = code fix suggester, cheap + fast. Everything else is Sonnet.
        return self.haiku_model if agent == "A4" else self.sonnet_model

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
        model = self._model_for_agent(agent)

        # JSON-only system prompt augmentation. Claude is reliable at this
        # but we still parse defensively below so a stray markdown fence
        # doesn't fail the whole call.
        sys_prompt = (
            system_prompt
            + "\n\nIMPORTANT: Respond with valid JSON only. "
            "No prose, no markdown code fences, no commentary."
        )

        # P2-S2.1 — refuse the call when its worst-case cost would blow
        # the per-run cap. Raises CostCapExceeded for the API layer to
        # turn into a 429.
        guard = get_cost_guard()
        await guard.check_pre_call(
            agent=agent,
            provider="anthropic",
            model=model,
            system_prompt=sys_prompt,
            user_prompt=user_prompt,
            max_output_tokens=max_output_tokens,
            user_action_id=user_action_id,
        )

        client = ChatAnthropic(
            model=model,
            api_key=self.api_key,
            temperature=temperature,
            max_tokens=max_output_tokens,
            timeout=self.request_timeout_s,
        )

        try:
            response = await client.ainvoke(
                [SystemMessage(content=sys_prompt), HumanMessage(content=user_prompt)]
            )
        except Exception as e:
            log.exception(
                "anthropic.invoke_failed",
                agent=agent,
                model=model,
                user_action_id=user_action_id,
            )
            raise

        raw_text = (
            response.content if isinstance(response.content, str) else str(response.content)
        )
        content = _parse_json(raw_text)

        usage: dict[str, Any] = getattr(response, "usage_metadata", {}) or {}
        input_tokens = int(usage.get("input_tokens", 0))
        output_tokens = int(usage.get("output_tokens", 0))
        # Anthropic surfaces cache reads under different keys depending on
        # langchain version — handle both.
        cached_tokens = int(
            usage.get("cache_read_input_tokens")
            or usage.get("cached_tokens")
            or 0
        )
        cost = calculate_cost(
            provider="anthropic",
            model=model,
            input_tokens=input_tokens,
            output_tokens=output_tokens,
            cached_tokens=cached_tokens,
        )
        # P2-S2.1 — record realized cost so the next call in this same
        # user_action sees the running spend during its pre-call check.
        await guard.record_actual(user_action_id=user_action_id, cost_usd=cost)

        return LlmResponse(
            content=content,
            raw_text=raw_text,
            input_tokens=input_tokens,
            output_tokens=output_tokens,
            cached_tokens=cached_tokens,
            cost_usd=cost,
            cached_hit=cached_tokens > 0,
            model=model,
            provider="anthropic",
            duration_ms=int((time.monotonic() - start) * 1000),
        )


def _parse_json(text: str) -> Any:
    """Parse Claude's text output as JSON. Strips ``` fences. Falls back to {_raw: ...}."""
    if not text:
        return {}
    s = text.strip()
    # Strip ```json ... ``` or ``` ... ``` fences
    if s.startswith("```"):
        first_newline = s.find("\n")
        if first_newline != -1:
            s = s[first_newline + 1 :]
        if s.endswith("```"):
            s = s[:-3]
        s = s.strip()
    try:
        return json.loads(s)
    except json.JSONDecodeError as e:
        log.warning("anthropic.json_parse_failed", error=str(e), preview=s[:200])
        return {"_raw": text}
