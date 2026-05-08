"""Cost-cap enforcement for LLM calls (P2-S2.1, Redis-backed since P2-S6).

Two-tier guard:
  1. Per-call estimate — refuses calls whose pessimistic projected cost
     would by itself blow the per-run budget. Cheap to compute, runs
     before the HTTP request to the provider.
  2. Per-run accumulator — sums actual realized cost across every
     invoke() in the same `user_action` and trips the breaker once the
     running total crosses {@code llm_max_cost_per_run}.

The accumulator lives in Redis under {@code nova:cost:run:{action_id}}
so multi-replica ai-agents share the same counter — same store and key
namespace as the backend's per-user-per-day cap, different concern.
INCRBYFLOAT is atomic, so we don't need a Python-side lock anymore.
Each key gets a 1-hour TTL: a runaway action whose owner forgot to
call reset() decays on its own rather than leaking.

Redis failures degrade open: writes are logged and swallowed, reads
fall back to 0.0. A telemetry outage shouldn't fail user actions.

Mock mode short-circuits both paths: the mock provider always returns
cost_usd=0 so neither check ever fires.
"""

from __future__ import annotations

from typing import Final

import structlog
from redis.asyncio import Redis
from redis.exceptions import RedisError

from nova_agents.config import settings
from nova_agents.llm.pricing import calculate_cost

log = structlog.get_logger()


class CostCapExceeded(Exception):
    """Raised when a planned or realized LLM cost would exceed the per-run cap."""

    def __init__(self, agent: str, projected_usd: float, cap_usd: float, reason: str) -> None:
        super().__init__(
            f"cost_cap_exceeded agent={agent} projected=${projected_usd:.4f} "
            f"cap=${cap_usd:.4f} reason={reason}"
        )
        self.agent = agent
        self.projected_usd = projected_usd
        self.cap_usd = cap_usd
        self.reason = reason


class LlmCostGuard:
    """Singleton — get the shared instance via {@link get_cost_guard}."""

    KEY_PREFIX: Final[str] = "nova:cost:run:"
    KEY_TTL_SECONDS: Final[int] = 3600  # 1h — actions are short-lived

    # Heuristic: 1 token ≈ 4 chars (LangChain / OpenAI guidance). For pre-call
    # input estimation we round up by 1.5x to be pessimistic about prompt
    # caching not kicking in.
    _CHARS_PER_TOKEN: Final[float] = 4.0
    _INPUT_PESSIMISM: Final[float] = 1.5

    def __init__(self, cap_usd: float, redis_client: Redis) -> None:
        self.cap_usd = cap_usd
        self._redis = redis_client

    @classmethod
    def _key(cls, user_action_id: str) -> str:
        return f"{cls.KEY_PREFIX}{user_action_id}"

    async def check_pre_call(
        self,
        *,
        agent: str,
        provider: str,
        model: str,
        system_prompt: str,
        user_prompt: str,
        max_output_tokens: int,
        user_action_id: str | None,
    ) -> None:
        """Refuse the call if its WORST-CASE cost alone would exceed the run cap.

        Considers already-spent so a thousand small calls also trip the
        cap, not just one huge one.
        """
        if self.cap_usd <= 0:
            return  # cap disabled
        projected = self._estimate_cost(
            provider=provider,
            model=model,
            system_prompt=system_prompt,
            user_prompt=user_prompt,
            max_output_tokens=max_output_tokens,
        )
        already_spent = await self.spend(user_action_id) if user_action_id else 0.0
        if already_spent + projected > self.cap_usd:
            log.warning(
                "cost_guard.pre_call_block",
                agent=agent,
                projected_usd=projected,
                already_spent_usd=already_spent,
                cap_usd=self.cap_usd,
                user_action_id=user_action_id,
            )
            raise CostCapExceeded(
                agent=agent,
                projected_usd=already_spent + projected,
                cap_usd=self.cap_usd,
                reason="pre_call_estimate",
            )

    async def record_actual(
        self,
        *,
        user_action_id: str | None,
        cost_usd: float,
    ) -> float:
        """Add a realized cost to the accumulator. Returns the new running total.

        Atomically INCRBYFLOAT + EXPIRE in one round-trip; on Redis
        failure logs a warning and returns 0.0 so callers don't fail.
        """
        if not user_action_id or cost_usd <= 0:
            return 0.0
        key = self._key(user_action_id)
        try:
            async with self._redis.pipeline(transaction=False) as pipe:
                pipe.incrbyfloat(key, cost_usd)
                pipe.expire(key, self.KEY_TTL_SECONDS)
                results = await pipe.execute()
            return float(results[0])
        except RedisError as exc:
            log.warning(
                "cost_guard.redis_write_failed",
                user_action_id=user_action_id,
                err=str(exc),
            )
            return 0.0

    async def spend(self, user_action_id: str | None) -> float:
        if not user_action_id:
            return 0.0
        try:
            raw = await self._redis.get(self._key(user_action_id))
            return float(raw) if raw else 0.0
        except RedisError as exc:
            log.warning(
                "cost_guard.redis_read_failed",
                user_action_id=user_action_id,
                err=str(exc),
            )
            return 0.0

    async def reset(self, user_action_id: str) -> None:
        """Drop the counter for an action. Caller invokes after the user_action
        completes so dead keys don't sit in Redis until TTL."""
        try:
            await self._redis.delete(self._key(user_action_id))
        except RedisError as exc:
            log.warning(
                "cost_guard.redis_delete_failed",
                user_action_id=user_action_id,
                err=str(exc),
            )

    # -----------------------------------------------------------------

    def _estimate_cost(
        self,
        *,
        provider: str,
        model: str,
        system_prompt: str,
        user_prompt: str,
        max_output_tokens: int,
    ) -> float:
        prompt_chars = len(system_prompt) + len(user_prompt)
        in_tokens = int(prompt_chars / self._CHARS_PER_TOKEN * self._INPUT_PESSIMISM)
        # Output is bounded by max_output_tokens; assume worst case.
        out_tokens = max_output_tokens
        return calculate_cost(
            provider=provider,
            model=model,
            input_tokens=in_tokens,
            output_tokens=out_tokens,
        )


# Module-level singleton — mock mode keeps it but never trips because
# mock returns cost_usd=0.
_guard: LlmCostGuard | None = None


def get_cost_guard() -> LlmCostGuard:
    global _guard
    if _guard is None:
        client = Redis(
            host=settings.redis_host,
            port=settings.redis_port,
            password=settings.redis_password or None,
            decode_responses=True,
        )
        _guard = LlmCostGuard(
            cap_usd=settings.llm_max_cost_per_run,
            redis_client=client,
        )
    return _guard
