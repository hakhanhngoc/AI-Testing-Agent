"""structlog configuration with PII redaction (P2-S5).

Mirrors the ``PiiMaskingConverter`` on the Java side: scrubs email
addresses, Bearer tokens, and IPv4 addresses from the rendered event
dict before it hits stdout (and downstream, Loki).

Deliberately NOT scrubbed:

- UUIDs (user IDs, action IDs, execution IDs) — required for
  cross-service log correlation joins.
- Source-code bodies passed in LLM prompts — corrupting the prompt
  would break the agent. The proper hardening is encryption-at-rest
  on ``llm_audit.user_prompt_sample``; tracked for P2-S6.
- The ``X-User-Action-ID`` header value (UUID, harmless).

The redactor walks every string value in the event dict — including
nested dicts and lists — so e.g. ``log.warn("...", error=str(exc))``
gets the same treatment as the top-level message.
"""

from __future__ import annotations

import re
from typing import Any

import structlog


_EMAIL = re.compile(r"[A-Za-z0-9_.+-]+@[A-Za-z0-9-]+\.[A-Za-z0-9.-]+")
_BEARER = re.compile(r"(?i)Bearer\s+[A-Za-z0-9._\-]+")
_IPV4 = re.compile(r"\b(?:\d{1,3}\.){3}\d{1,3}\b")


def _mask(text: str) -> str:
    out = _BEARER.sub("Bearer <token>", text)
    out = _EMAIL.sub("<email>", out)
    out = _IPV4.sub("<ip>", out)
    return out


def _walk(value: Any) -> Any:
    if isinstance(value, str):
        return _mask(value)
    if isinstance(value, dict):
        return {k: _walk(v) for k, v in value.items()}
    if isinstance(value, list):
        return [_walk(v) for v in value]
    if isinstance(value, tuple):
        return tuple(_walk(v) for v in value)
    return value


def pii_redactor(_logger: Any, _method: str, event_dict: dict[str, Any]) -> dict[str, Any]:
    """structlog processor that scrubs PII from every string field.

    Runs late in the chain so structured fields added by upstream
    processors (timestamps, log levels, traceId) get filtered too. The
    one allow-listed key is ``user_action_id`` because UUIDs never match
    the patterns above and skipping the walk on it shaves a tiny bit
    off the hot audit-emit path.
    """
    return _walk(event_dict)


def configure_structlog() -> None:
    """Wire the redactor into the global structlog config.

    Call once at application startup (FastAPI lifespan hook). Idempotent.
    """
    structlog.configure(
        processors=[
            structlog.contextvars.merge_contextvars,
            structlog.processors.add_log_level,
            structlog.processors.TimeStamper(fmt="iso", utc=True),
            structlog.processors.StackInfoRenderer(),
            structlog.processors.format_exc_info,
            pii_redactor,
            structlog.processors.JSONRenderer(),
        ],
        wrapper_class=structlog.stdlib.BoundLogger,
        cache_logger_on_first_use=True,
    )
