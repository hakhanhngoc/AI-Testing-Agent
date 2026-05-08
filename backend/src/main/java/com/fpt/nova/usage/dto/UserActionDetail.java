package com.fpt.nova.usage.dto;

import java.util.List;

/** GET /api/usage/action/{id} — one action + the LLM calls underneath it. */
public record UserActionDetail(
        UserActionRow action,
        List<LlmCallRow> llmCalls
) {}
