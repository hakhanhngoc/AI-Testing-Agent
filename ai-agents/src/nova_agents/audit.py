"""Audit helper — posts one llm_audit row back to the backend per invoke.

The backend owns the llm_audit table (Spring Boot Flyway schema). Rather
than duplicating the SQLAlchemy mapping on the Python side, we call the
internal REST endpoint so schema evolution stays in one codebase.

Failure mode: if the backend is unreachable we log and swallow — losing
an audit row is preferable to failing a user action because telemetry
upstream was down. Production ops should add retry + dead-letter in
Sprint 4.
"""

from __future__ import annotations

from typing import Any

import httpx
import structlog

from nova_agents.config import settings
from nova_agents.llm.base import LlmResponse

log = structlog.get_logger()


async def emit_audit(
    *,
    user_action_id: str,
    agent: str,
    response: LlmResponse,
    prompt_version: str,
    stage_name: str | None = None,
    pipeline_run_id: str | None = None,
    error_code: str | None = None,
) -> None:
    """POST the llm_audit row to the backend. Never raises."""
    payload: dict[str, Any] = {
        "userActionId": user_action_id,
        "pipelineRunId": pipeline_run_id,
        "stageName": stage_name or agent,
        "agentName": agent,
        "provider": response.provider,
        "model": response.model,
        "promptVersion": prompt_version,
        "inputTokens": response.input_tokens,
        "outputTokens": response.output_tokens,
        "cachedTokens": response.cached_tokens,
        "cachedHit": response.cached_hit,
        "costUsd": float(response.cost_usd),
        "durationMs": response.duration_ms,
        "errorCode": error_code,
    }
    url = f"{settings.backend_url.rstrip('/')}/api/internal/llm-audit"
    headers: dict[str, str] = {}
    if settings.internal_secret:
        headers[settings.internal_secret_header] = settings.internal_secret
    try:
        async with httpx.AsyncClient(timeout=5.0) as client:
            resp = await client.post(url, json=payload, headers=headers)
            resp.raise_for_status()
    except Exception as e:
        log.warning(
            "audit.post_failed",
            agent=agent,
            user_action_id=user_action_id,
            error=str(e),
        )
