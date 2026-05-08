"""Smoke test for ai-agents cost_guard.LlmCostGuard against an in-process
Redis (fakeredis) — same client API as redis.asyncio so the production
code path runs verbatim, just with no network.

Run from repo root:
    python .smoke/smoke_cost_guard.py
"""
from __future__ import annotations

import asyncio
import sys
from pathlib import Path

REPO = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(REPO / "ai-agents" / "src"))

import fakeredis.aioredis  # noqa: E402

from nova_agents.llm.cost_guard import (  # noqa: E402
    CostCapExceeded,
    LlmCostGuard,
)

passed = 0
failed = 0


def check(label: str, ok: bool, detail: str = "") -> None:
    global passed, failed
    if ok:
        print(f"OK   {label}")
        passed += 1
    else:
        print(f"FAIL {label}{(' — ' + detail) if detail else ''}")
        failed += 1


async def main() -> None:
    fake = fakeredis.aioredis.FakeRedis(decode_responses=True)
    guard = LlmCostGuard(cap_usd=1.00, redis_client=fake)
    action_a = "00000000-0000-0000-0000-00000000aaaa"
    action_b = "00000000-0000-0000-0000-00000000bbbb"

    # 1. spend on a fresh action returns 0
    s0 = await guard.spend(action_a)
    check("spend on fresh action == 0", s0 == 0.0, f"got {s0}")

    # 2. record_actual increments and returns running total
    t1 = await guard.record_actual(user_action_id=action_a, cost_usd=0.30)
    check("record_actual #1 returns 0.30", abs(t1 - 0.30) < 1e-9, f"got {t1}")
    t2 = await guard.record_actual(user_action_id=action_a, cost_usd=0.40)
    check("record_actual #2 returns 0.70", abs(t2 - 0.70) < 1e-9, f"got {t2}")
    s1 = await guard.spend(action_a)
    check("spend after two records == 0.70", abs(s1 - 0.70) < 1e-9, f"got {s1}")

    # 3. TTL is set on the key (1h = 3600s, allow some slack)
    ttl = await fake.ttl(LlmCostGuard._key(action_a))
    check("ttl set ~3600s on first INCR", 3500 <= ttl <= 3600, f"got ttl={ttl}")

    # 4. record_actual is per-action — action_b independent of action_a
    s_b = await guard.spend(action_b)
    check("spend on different action == 0 (isolation)", s_b == 0.0, f"got {s_b}")
    await guard.record_actual(user_action_id=action_b, cost_usd=0.10)
    s_a_again = await guard.spend(action_a)
    check("action A unaffected by action B writes", abs(s_a_again - 0.70) < 1e-9, f"got {s_a_again}")

    # 5. reset() drops the key
    await guard.reset(action_a)
    s_after = await guard.spend(action_a)
    check("spend after reset == 0", s_after == 0.0, f"got {s_after}")

    # 6. pre_call below cap — should NOT raise
    raised = False
    try:
        await guard.check_pre_call(
            agent="A2",
            provider="anthropic",
            model="claude-sonnet-4-6",
            system_prompt="You are a helpful assistant.",
            user_prompt="x" * 100,           # ~100 chars
            max_output_tokens=100,            # small output
            user_action_id=action_b,
        )
    except CostCapExceeded:
        raised = True
    check("pre_call below cap does not raise", not raised)

    # 7. pre_call > cap on a fresh action — SHOULD raise CostCapExceeded.
    #    Use a tiny cap to make the trip unambiguous regardless of pricing.
    tight = LlmCostGuard(cap_usd=0.001, redis_client=fake)
    raised = False
    err: CostCapExceeded | None = None
    try:
        await tight.check_pre_call(
            agent="A2",
            provider="anthropic",
            model="claude-sonnet-4-6",
            system_prompt="You are a helpful assistant.",
            user_prompt="x" * 1000,
            max_output_tokens=2000,
            user_action_id="00000000-0000-0000-0000-00000000cccc",
        )
    except CostCapExceeded as e:
        raised = True
        err = e
    check("pre_call worst-case > cap raises 429", raised)
    if err is not None:
        check("err carries projected_usd > cap", err.projected_usd > 0.001, f"projected={err.projected_usd}")
        check("err.reason == 'pre_call_estimate'", err.reason == "pre_call_estimate", f"got {err.reason}")

    # 8. Cumulative — spend below cap, but cumulative + projected > cap → raise
    action_c = "00000000-0000-0000-0000-00000000dddd"
    # Burn 0.95 of the 1.00 cap
    await guard.record_actual(user_action_id=action_c, cost_usd=0.95)
    raised = False
    try:
        await guard.check_pre_call(
            agent="A2",
            provider="anthropic",
            model="claude-sonnet-4-6",
            system_prompt="",
            user_prompt="x" * 200,            # small but not free
            max_output_tokens=4000,
            user_action_id=action_c,
        )
    except CostCapExceeded:
        raised = True
    check("cumulative + projected > cap raises", raised)

    # 9. cap_usd=0 disables the guard entirely
    disabled = LlmCostGuard(cap_usd=0.0, redis_client=fake)
    raised = False
    try:
        await disabled.check_pre_call(
            agent="A2",
            provider="anthropic",
            model="claude-sonnet-4-6",
            system_prompt="",
            user_prompt="x" * 100_000,
            max_output_tokens=8000,
            user_action_id="00000000-0000-0000-0000-00000000eeee",
        )
    except CostCapExceeded:
        raised = True
    check("cap=0 disables pre_call check", not raised)

    # 10. None action_id is no-op (e.g. mock provider doesn't have one)
    check("spend(None) == 0", await guard.spend(None) == 0.0)
    check("record_actual(None, ...) == 0", await guard.record_actual(user_action_id=None, cost_usd=1.0) == 0.0)

    # 11. cost_usd <= 0 is no-op
    t = await guard.record_actual(user_action_id=action_b, cost_usd=0.0)
    check("record_actual cost=0 is no-op", t == 0.0)

    # 12. Key namespacing — keys live under nova:cost:run:*
    keys = await fake.keys(f"{LlmCostGuard.KEY_PREFIX}*")
    check("keys namespaced under nova:cost:run:*", len(keys) >= 1, f"keys={keys}")

    print("---")
    print(f"passed={passed} failed={failed}")
    sys.exit(0 if failed == 0 else 1)


if __name__ == "__main__":
    asyncio.run(main())
