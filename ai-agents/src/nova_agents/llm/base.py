"""Abstract LLM provider.

Every agent call is mediated by this interface so we can:
  - Swap providers per-agent (Gemini for A1, Claude for A2/A3/A4)
  - Swap in MockLlmProvider during dev / CI (LLM_MOCK_MODE=true)
  - Attach cost + token telemetry uniformly (llm_audit)
  - Enforce hard caps (max_output_tokens, per-run cost)
"""

from __future__ import annotations

from abc import ABC, abstractmethod
from dataclasses import dataclass
from typing import Any


@dataclass(frozen=True)
class LlmResponse:
    """Normalized response from any provider."""

    content: Any                   # parsed structured output (already-validated)
    raw_text: str                  # raw LLM text output
    input_tokens: int
    output_tokens: int
    cached_tokens: int = 0         # prompt-cache hit tokens (if supported)
    cost_usd: float = 0.0
    cached_hit: bool = False
    model: str = ""
    provider: str = ""
    duration_ms: int = 0


class LlmProvider(ABC):
    """Base LLM provider. Implementations: AnthropicProvider, VertexProvider, MockLlmProvider."""

    @abstractmethod
    async def invoke(
        self,
        *,
        agent: str,                 # e.g. "A1", "A2_scenario", "A3", "A4"
        prompt_version: str,        # e.g. "v1", "v1.2" — used for cache key
        system_prompt: str,
        user_prompt: str,
        response_schema: dict | None = None,   # JSON Schema for structured output
        max_output_tokens: int = 4096,
        temperature: float = 0.2,
        user_action_id: str | None = None,     # for llm_audit tagging
    ) -> LlmResponse:
        """Invoke the LLM and return a normalized response."""
        raise NotImplementedError

    @abstractmethod
    def supports_structured_output(self) -> bool:
        """True if the provider reliably emits response_schema-conformant JSON."""
        raise NotImplementedError
