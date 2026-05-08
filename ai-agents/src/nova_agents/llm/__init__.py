"""LLM provider abstraction.

Agents never call Anthropic / Vertex directly — they go through
`LlmProvider.invoke(...)`. In Sprint 1 development without real API keys,
`LLM_MOCK_MODE=true` swaps the concrete provider for `MockLlmProvider`,
which returns deterministic fixture responses.
"""

from nova_agents.llm.base import LlmProvider, LlmResponse
from nova_agents.llm.factory import get_llm_provider
from nova_agents.llm.mock_provider import MockLlmProvider

__all__ = [
    "LlmProvider",
    "LlmResponse",
    "MockLlmProvider",
    "get_llm_provider",
]
