"""Provider factory — selects per-agent LLM.

Config mapping (per NOVA_EXECUTION_PLAN.md §2.6):
    A1 -> Gemini 2.5 Pro (Vertex)    — long context, code analysis
    A2 -> Claude Sonnet 4.6          — structured output, scenarios + testcases
    A3 -> Claude Sonnet 4.6          — Playwright JSON
    A4 -> Claude Haiku 4.5           — cheap diff suggestions

If LLM_MOCK_MODE=true (default for dev/CI without API keys), all agents
resolve to MockLlmProvider regardless of model mapping.

Provider instances are cached as module-level singletons because each
(Anthropic | Vertex) client opens an HTTPX connection pool. Recreating
per-request would defeat keep-alive and pricing-cache amortization.
"""

from __future__ import annotations

import structlog

from nova_agents.config import settings
from nova_agents.llm.base import LlmProvider
from nova_agents.llm.mock_provider import MockLlmProvider

log = structlog.get_logger()

_providers: dict[str, LlmProvider] = {}

# Agents that should be served by Vertex (Gemini). Anything not in this
# set falls through to Anthropic (Claude).
_VERTEX_AGENTS = {"A1"}


def get_llm_provider(agent: str) -> LlmProvider:
    """Return the configured LlmProvider for the given agent ('A1', 'A2_scenario', etc)."""
    if settings.llm_mock_mode:
        if "mock" not in _providers:
            log.warning(
                "llm.mock_mode_enabled",
                reason="LLM_MOCK_MODE=true — all agents return fixture responses",
            )
            _providers["mock"] = MockLlmProvider()
        return _providers["mock"]

    if agent in _VERTEX_AGENTS:
        return _vertex_provider()
    return _anthropic_provider()


def _anthropic_provider() -> LlmProvider:
    if "anthropic" in _providers:
        return _providers["anthropic"]
    # Lazy import so apps running in mock mode don't pay the langchain
    # import cost or fail when the SDK isn't installed.
    from nova_agents.llm.anthropic_provider import AnthropicProvider

    if not settings.anthropic_api_key:
        raise RuntimeError(
            "ANTHROPIC_API_KEY is empty but LLM_MOCK_MODE=false. "
            "Either set the key or flip LLM_MOCK_MODE=true."
        )
    log.info("llm.anthropic_provider_initialized",
             sonnet=settings.anthropic_model_sonnet,
             haiku=settings.anthropic_model_haiku)
    provider = AnthropicProvider(
        api_key=settings.anthropic_api_key,
        sonnet_model=settings.anthropic_model_sonnet,
        haiku_model=settings.anthropic_model_haiku,
    )
    _providers["anthropic"] = provider
    return provider


def _vertex_provider() -> LlmProvider:
    if "vertex" in _providers:
        return _providers["vertex"]
    from nova_agents.llm.vertex_provider import VertexProvider

    if not settings.google_vertex_project_id:
        raise RuntimeError(
            "GOOGLE_VERTEX_PROJECT_ID is empty but LLM_MOCK_MODE=false. "
            "Either set the project id (and ADC creds) or flip LLM_MOCK_MODE=true."
        )
    log.info("llm.vertex_provider_initialized",
             project=settings.google_vertex_project_id,
             location=settings.google_vertex_location,
             model=settings.google_vertex_model_gemini)
    provider = VertexProvider(
        project_id=settings.google_vertex_project_id,
        location=settings.google_vertex_location,
        model=settings.google_vertex_model_gemini,
    )
    _providers["vertex"] = provider
    return provider
