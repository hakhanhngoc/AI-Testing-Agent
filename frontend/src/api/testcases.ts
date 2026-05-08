import { api } from './client';
import type { GeneratedBy, PagedResponse } from './scenarios';

export type TestCaseStatus = 'DRAFT' | 'READY' | 'EXECUTED' | 'PASSED' | 'FAILED';
export type TestCasePriority = 'CRITICAL' | 'HIGH' | 'MEDIUM' | 'LOW';

export interface TestCaseSummary {
  id: string;
  scenarioId: string | null;
  scenarioTitle: string | null;
  scenarioModule: string | null;
  title: string;
  priority: TestCasePriority;
  status: TestCaseStatus;
  generatedBy: GeneratedBy;
  version: number;
  createdAt: string;
  updatedAt: string;
}

export interface TestCaseListQuery {
  scenarioId?: string;
  status?: TestCaseStatus[];
  priority?: TestCasePriority[];
  generatedBy?: GeneratedBy;
  search?: string;
  page?: number;
  size?: number;
}

function toQuery(q: TestCaseListQuery): string {
  const params = new URLSearchParams();
  if (q.scenarioId) params.set('scenarioId', q.scenarioId);
  if (q.search) params.set('search', q.search);
  if (q.generatedBy) params.set('generatedBy', q.generatedBy);
  if (q.status?.length) for (const s of q.status) params.append('status', s);
  if (q.priority?.length) for (const p of q.priority) params.append('priority', p);
  params.set('page', String(q.page ?? 0));
  params.set('size', String(q.size ?? 20));
  return params.toString();
}

export interface TestCaseGenerateResponse {
  userActionId: string;
  scenarioId: string;
  testCasesCreated: number;
  droppedInvalid: number;
  testCases: TestCaseSummary[];
}

export interface TestCaseUpdateRequest {
  title?: string;
  precondition?: string;
  priority?: TestCasePriority;
  status?: TestCaseStatus;
}

export const testCasesApi = {
  list: (query: TestCaseListQuery = {}) =>
    api.get<PagedResponse<TestCaseSummary>>(`/testcases?${toQuery(query)}`),

  generate: (scenarioId: string) =>
    api.post<TestCaseGenerateResponse>('/testcases/generate', { scenarioId }),

  update: (id: string, patch: TestCaseUpdateRequest) =>
    api.patch<TestCaseSummary>(`/testcases/${id}`, patch),
};
