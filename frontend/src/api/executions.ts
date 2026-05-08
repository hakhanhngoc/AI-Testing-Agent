import { api } from './client';
import type { PagedResponse } from './scenarios';

export type ExecutionStatus = 'QUEUED' | 'RUNNING' | 'PASSED' | 'FAILED' | 'ERROR';
export type RunMode = 'silent' | 'recorded';
export type TestResultStatus = 'PASSED' | 'FAILED' | 'SKIPPED' | 'ERROR';

export interface ExecutionSummary {
  id: string;
  playwrightTestId: string | null;
  testCaseId: string | null;
  testCaseTitle: string | null;
  scenarioId: string | null;
  scenarioTitle: string | null;
  status: ExecutionStatus;
  runMode: RunMode;
  browserType: string | null;
  startedAt: string | null;
  completedAt: string | null;
  durationMs: number | null;
  dispatchedBy: string | null;
  createdAt: string;
}

export interface TestResultRow {
  id: string;
  executionId: string | null;
  testCaseId: string | null;
  testCaseTitle: string | null;
  status: TestResultStatus;
  failedStepOrder: number | null;
  errorMessage: string | null;
  screenshotUrl: string | null;
  reviewStatus: string | null;
  createdAt: string;
}

export interface ExecutionDetail {
  id: string;
  playwrightTestId: string | null;
  playwrightTestSuite: string | null;
  testCaseId: string | null;
  testCaseTitle: string | null;
  scenarioId: string | null;
  scenarioTitle: string | null;
  status: ExecutionStatus;
  runMode: RunMode;
  browserType: string | null;
  viewportW: number | null;
  viewportH: number | null;
  startedAt: string | null;
  completedAt: string | null;
  durationMs: number | null;
  logsUrl: string | null;
  traceUrl: string | null;
  videoUrl: string | null;
  dispatchedBy: string | null;
  pipelineRunId: string | null;
  createdAt: string;
  results: TestResultRow[];
}

export interface DashboardSummary {
  totalRuns: number;
  passed: number;
  failed: number;
  errored: number;
  passRate: number;
  avgDurationMs: number | null;
}

export interface DispatchRequest {
  mode?: RunMode;
  browser?: 'chromium' | 'firefox' | 'webkit';
  headless?: boolean;
  viewportWidth?: number;
  viewportHeight?: number;
}

export interface ExecutionListQuery {
  playwrightTestId?: string;
  testCaseId?: string;
  scenarioId?: string;
  status?: ExecutionStatus[];
  page?: number;
  size?: number;
}

function toQuery(q: ExecutionListQuery): string {
  const params = new URLSearchParams();
  if (q.playwrightTestId) params.set('playwrightTestId', q.playwrightTestId);
  if (q.testCaseId) params.set('testCaseId', q.testCaseId);
  if (q.scenarioId) params.set('scenarioId', q.scenarioId);
  if (q.status?.length) for (const s of q.status) params.append('status', s);
  params.set('page', String(q.page ?? 0));
  params.set('size', String(q.size ?? 20));
  return params.toString();
}

export const executionsApi = {
  list: (query: ExecutionListQuery = {}) =>
    api.get<PagedResponse<ExecutionSummary>>(`/executions?${toQuery(query)}`),

  get: (id: string) => api.get<ExecutionDetail>(`/executions/${id}`),

  summary: (days = 7) => api.get<DashboardSummary>(`/executions/summary?days=${days}`),

  recentFailures: () => api.get<ExecutionSummary[]>('/executions/failures'),

  dispatch: (playwrightTestId: string, req: DispatchRequest = {}) =>
    api.post<ExecutionDetail>(`/playwright/${playwrightTestId}/dispatch`, req),

  /**
   * Phase 2 Sprint 4: SSE bridge URL. Builder rather than EventSource
   * itself because the caller wires `addEventListener` per event type
   * and EventSource resource ownership belongs to the React lifecycle.
   *
   * Auth rides on the HttpOnly `nova_access_token` cookie. The caller
   * must construct the EventSource with `{ withCredentials: true }` so
   * the cookie is sent.
   */
  eventStreamUrl: (executionId: string): string => {
    const baseUrl = import.meta.env.VITE_API_BASE_URL ?? '/api';
    return `${baseUrl}/executions/${executionId}/events`;
  },
};
