"""Per-agent orchestration logic.

Sprint 1-4 served all agents through ``nova_agents.api`` directly with the
LlmProvider abstraction. Phase 2 adds richer agents that need source-code
parsing or LangGraph state machines on top of plain LLM calls — those go
here. Currently:

  * a1.py — Tree-sitter source analyzer (Java focus, P2-S2)

The endpoints in ``nova_agents.api`` switch to these implementations when
``LLM_MOCK_MODE=false`` and fall back to MockLlmProvider fixtures
otherwise so dev / CI without API keys still works.
"""
