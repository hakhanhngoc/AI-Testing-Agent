import { api } from './client';
import type { PagedResponse } from './scenarios';

export type ActionType =
  | 'SCENARIO_GENERATE'
  | 'TESTCASE_GENERATE'
  | 'PLAYWRIGHT_GENERATE'
  | 'PIPELINE_RUN_FULL'
  | 'FIX_SUGGESTION_RETRY'
  | 'FIX_SUGGESTION_AUTO'
  | 'DISPATCH_TO_RUNNER'
  | 'SETTINGS_TEST';

export type ActionStatus = 'RUNNING' | 'COMPLETED' | 'FAILED' | 'CANCELLED';
export type UsagePeriod = 'TODAY' | 'WEEK' | 'MONTH' | 'CUSTOM';

export const ACTION_TYPE_LABELS: Record<ActionType, string> = {
  SCENARIO_GENERATE: 'Scenario generation',
  TESTCASE_GENERATE: 'Test case generation',
  PLAYWRIGHT_GENERATE: 'Playwright JSON generation',
  PIPELINE_RUN_FULL: 'Full pipeline run',
  FIX_SUGGESTION_RETRY: 'Fix suggestion (retry)',
  FIX_SUGGESTION_AUTO: 'Fix suggestion (auto)',
  DISPATCH_TO_RUNNER: 'Runner dispatch',
  SETTINGS_TEST: 'Settings LLM test',
};

export interface UsageTotals {
  actions: number;
  tokensInput: number;
  tokensOutput: number;
  tokensCached: number;
  costUsd: number;
  costSavedUsd: number;
}

export interface UsageActionBreakdown {
  actionType: ActionType;
  count: number;
  tokensInput: number;
  tokensOutput: number;
  costUsd: number;
}

export interface UsageSummary {
  period: { from: string; to: string };
  totals: UsageTotals;
  breakdownByAction: UsageActionBreakdown[];
}

export interface UserActionRow {
  id: string;
  actionType: ActionType;
  status: ActionStatus;
  entityType: string | null;
  entityId: string | null;
  startedAt: string;
  finishedAt: string | null;
  durationMs: number | null;
  tokensInput: number;
  tokensOutput: number;
  costUsd: number;
  errorMessage: string | null;
}

export interface LlmCallRow {
  id: string;
  stageName: string | null;
  agentName: string | null;
  provider: string | null;
  model: string | null;
  inputTokens: number;
  outputTokens: number;
  cachedHit: boolean;
  costUsd: number;
  durationMs: number | null;
  errorCode: string | null;
  createdAt: string;
}

export interface UserActionDetail {
  action: UserActionRow;
  llmCalls: LlmCallRow[];
}

function fmtDate(d: Date): string {
  return d.toISOString().slice(0, 10);
}

export const usageApi = {
  summary: (period: UsagePeriod = 'TODAY', from?: Date, to?: Date) => {
    const params = new URLSearchParams({ period });
    if (period === 'CUSTOM' && from && to) {
      params.set('from', fmtDate(from));
      params.set('to', fmtDate(to));
    }
    return api.get<UsageSummary>(`/usage/me/summary?${params.toString()}`);
  },

  listActions: (page = 0, size = 20) =>
    api.get<PagedResponse<UserActionRow>>(`/usage/me/actions?page=${page}&size=${size}`),

  getAction: (id: string) => api.get<UserActionDetail>(`/usage/action/${id}`),
};
