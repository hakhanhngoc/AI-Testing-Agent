"""Google Vertex AI Gemini provider for A1 source-code analysis.

Gemini 2.5 Pro has a 2M token context window which makes it the right
choice for whole-repo code analysis (NOVA_EXECUTION_PLAN.md §2.6).
We don't use it for A2/A3/A4 because Claude Sonnet's structured output
is more reliable for the JSON contracts those agents must emit.

Authentication relies on Application Default Credentials — set
GOOGLE_APPLICATION_CREDENTIALS to a service-account JSON key file path
in the runtime environment. The provider trusts ADC and never
round-trips the key through Python.
"""

from __future__ import annotations

import json
import time
from typing import Any

import structlog
from langchain_core.messages import HumanMessage, SystemMessage
from langchain_google_vertexai import ChatVertexAI

from nova_agents.llm.base import LlmProvider, LlmResponse
from nova_agents.llm.cost_guard import get_cost_guard
from nova_agents.llm.pricing import calculate_cost

log = structlog.get_logger()


class VertexProvider(LlmProvider):
    """Wraps ChatVertexAI for the A1 long-context source analysis call."""

    def __init__(
        self,
        project_id: str,
        location: str,
        model: str = "gemini-2.5-pro",
        request_timeout_s: int = 180,
    ) -> None:
        if not project_id:
            raise ValueError(
                "VertexProvider requires a project_id — set GOOGLE_VERTEX_PROJECT_ID"
            )
        self.project_id = project_id
        self.location = location
        self.model = model
        self.request_timeout_s = request_timeout_s

    def supports_structured_output(self) -> bool:
        return True

    async def invoke(
        self,
        *,
        agent: str,
        prompt_version: str,
        system_prompt: str,
        user_prompt: str,
        response_schema: dict | None = None,
        max_output_tokens: int = 8000,
        temperature: float = 0.2,
        user_action_id: str | None = None,
    ) -> LlmResponse:
        start = time.monotonic()

        sys_prompt = (
            system_prompt
            + "\n\nIMPORTANT: Respond with valid JSON only. "
            "No prose, no markdown code fences, no commentary."
        )

        # P2-S2.1 — refuse the call when its worst-case cost would blow
        # the per-run cap. Same guard instance shared with AnthropicProvider
        # so a mixed-provider run shares the same accumulator.
        guard = get_cost_guard()
        await guard.check_pre_call(
            agent=agent,
            provider="google_vertex",
            model=self.model,
            system_prompt=sys_prompt,
            user_prompt=user_prompt,
            max_output_tokens=max_output_tokens,
            user_action_id=user_action_id,
        )

        client = ChatVertexAI(
            model=self.model,
            project=self.project_id,
            location=self.location,
            temperature=temperature,
            max_output_tokens=max_output_tokens,
            # Vertex SDK's request timeout is set on the underlying client
            # via the request_timeout kwarg. langchain forwards it.
            request_timeout=self.request_timeout_s,
        )

        try:
            response = await client.ainvoke(
                [SystemMessage(content=sys_prompt), HumanMessage(content=user_prompt)]
            )
        except Exception as e:
            log.exception(
                "vertex.invoke_failed",
                agent=agent,
                model=self.model,
                user_action_id=user_action_id,
            )
            raise

        raw_text = (
            response.content if isinstance(response.content, str) else str(response.content)
        )
        content = _parse_json(raw_text)

        usage: dict[str, Any] = getattr(response, "usage_metadata", {}) or {}
        # Gemini SDK uses prompt/candidates while the LangChain wrapper
        # normalizes to input/output. Handle both.
        input_tokens = int(
            usage.get("input_tokens") or usage.get("prompt_token_count") or 0
        )
        output_tokens = int(
            usage.get("output_tokens") or usage.get("candidates_token_count") or 0
        )
        cached_tokens = int(usage.get("cached_content_token_count") or 0)
        cost = calculate_cost(
            provider="google_vertex",
            model=self.model,
            input_tokens=input_tokens,
            output_tokens=output_tokens,
            cached_tokens=cached_tokens,
        )
        # P2-S2.1 — record realized cost so the next call in the same
        # user_action sees the running spend.
        await guard.record_actual(user_action_id=user_action_id, cost_usd=cost)

        return LlmResponse(
            content=content,
            raw_text=raw_text,
            input_tokens=input_tokens,
            output_tokens=output_tokens,
            cached_tokens=cached_tokens,
            cost_usd=cost,
            cached_hit=cached_tokens > 0,
            model=self.model,
            provider="google_vertex",
            duration_ms=int((time.monotonic() - start) * 1000),
        )


def _parse_json(text: str) -> Any:
    """Same defensive JSON parser as AnthropicProvider — Gemini occasionally fences."""
    if not text:
        return {}
    s = text.strip()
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
        log.warning("vertex.json_parse_failed", error=str(e), preview=s[:200])
        return {"_raw": text}
