import { api } from './client';
import type { PagedResponse } from './scenarios';

export type PlaywrightTestStatus = 'GENERATED' | 'VALIDATED' | 'EXECUTABLE';

export interface PlaywrightTestSummary {
  id: string;
  testCaseId: string | null;
  testCaseTitle: string | null;
  scenarioId: string | null;
  scenarioTitle: string | null;
  schemaVersion: string;
  testSuite: string | null;
  testCount: number;
  status: PlaywrightTestStatus;
  version: number;
  createdAt: string;
  updatedAt: string;
}

export interface PlaywrightTestDetail {
  id: string;
  testCaseId: string | null;
  testCaseTitle: string | null;
  scenarioId: string | null;
  scenarioTitle: string | null;
  schemaVersion: string;
  jsonContent: Record<string, unknown>;
  scriptContent: string | null;
  status: PlaywrightTestStatus;
  version: number;
  createdAt: string;
  updatedAt: string;
}

export interface PlaywrightListQuery {
  testCaseId?: string;
  scenarioId?: string;
  status?: PlaywrightTestStatus[];
  page?: number;
  size?: number;
}

function toQuery(q: PlaywrightListQuery): string {
  const params = new URLSearchParams();
  if (q.testCaseId) params.set('testCaseId', q.testCaseId);
  if (q.scenarioId) params.set('scenarioId', q.scenarioId);
  if (q.status?.length) for (const s of q.status) params.append('status', s);
  params.set('page', String(q.page ?? 0));
  params.set('size', String(q.size ?? 20));
  return params.toString();
}

export interface PlaywrightGenerateRequest {
  testCaseId: string;
  baseUrl: string;
}

export interface PlaywrightGenerateResponse {
  userActionId: string;
  testCaseId: string;
  playwrightTestId: string;
  playwrightTest: PlaywrightTestDetail;
}

export interface PlaywrightUpdateRequest {
  jsonContent?: Record<string, unknown>;
  status?: PlaywrightTestStatus;
}

export const playwrightApi = {
  list: (query: PlaywrightListQuery = {}) =>
    api.get<PagedResponse<PlaywrightTestSummary>>(`/playwright?${toQuery(query)}`),

  get: (id: string) => api.get<PlaywrightTestDetail>(`/playwright/${id}`),

  generate: (req: PlaywrightGenerateRequest) =>
    api.post<PlaywrightGenerateResponse>('/playwright/generate', req),

  update: (id: string, patch: PlaywrightUpdateRequest) =>
    api.patch<PlaywrightTestDetail>(`/playwright/${id}`, patch),
};
