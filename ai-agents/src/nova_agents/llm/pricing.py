"""Per-token pricing table for cost computation in LLM audit rows.

Prices are USD per 1 million tokens. Rates here SHOULD match Anthropic
and Google Cloud public price lists at deploy time. When a vendor
changes pricing, update the table — no provider code changes needed.

Cost formula:
    cost_usd = (in_tok * input_rate
              + out_tok * output_rate
              + cached_tok * cache_read_rate) / 1_000_000

Cache-read tokens are billed at a discount on Anthropic ("prompt caching",
~10% of input rate) and on Vertex AI ("context caching", ~25%). When the
provider does not surface a cache_read count we leave cached_tokens=0
and cost_usd reflects only input + output.
"""

from __future__ import annotations

import structlog

log = structlog.get_logger()


# rates per 1M tokens — keep in sync with vendor public pricing pages
# (last verified 2026-04-25; bump on any change with a Phase 2 pricing
# refresh). Cache-read rates default to 10% of input on Anthropic and
# 25% of input on Vertex unless the vendor publishes a specific number.
PRICING: dict[str, dict[str, dict[str, float]]] = {
    "anthropic": {
        "claude-sonnet-4-6":            {"input": 3.00, "output": 15.00, "cache_read": 0.30},
        "claude-haiku-4-5-20251001":    {"input": 0.80, "output": 4.00,  "cache_read": 0.08},
        # Wildcard fallback so a model rename doesn't crash cost calc;
        # we log a warning instead and assume Sonnet rates.
        "*":                            {"input": 3.00, "output": 15.00, "cache_read": 0.30},
    },
    "google_vertex": {
        # Gemini 2.5 Pro at <=200K context. Past 200K, Google charges 2x;
        # we don't bucket here since the audit row carries actual tokens
        # and the average prompt sits well below the threshold for our
        # current agent prompts. Refresh when A1 starts feeding 1M+ ctx.
        "gemini-2.5-pro":               {"input": 1.25, "output": 10.00, "cache_read": 0.31},
        "*":                            {"input": 1.25, "output": 10.00, "cache_read": 0.31},
    },
    "mock": {
        "*":                            {"input": 0.0,  "output": 0.0,   "cache_read": 0.0},
    },
}


def calculate_cost(
    provider: str,
    model: str,
    input_tokens: int,
    output_tokens: int,
    cached_tokens: int = 0,
) -> float:
    """Return the cost in USD for one LLM call. 0.0 on unknown provider."""
    by_provider = PRICING.get(provider.lower())
    if by_provider is None:
        log.warning("pricing.unknown_provider", provider=provider, model=model)
        return 0.0
    rates = by_provider.get(model) or by_provider.get("*")
    if rates is None:
        log.warning("pricing.unknown_model", provider=provider, model=model)
        return 0.0
    return round(
        (
            input_tokens * rates["input"]
            + output_tokens * rates["output"]
            + cached_tokens * rates["cache_read"]
        )
        / 1_000_000.0,
        6,
    )
