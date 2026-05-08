import { api } from './client';

export type ScenarioStatus = 'DRAFT' | 'IN_REVIEW' | 'APPROVED' | 'ARCHIVED';
export type ScenarioType = 'HAPPY_PATH' | 'EDGE_CASE' | 'NEGATIVE' | 'BOUNDARY';
export type ScenarioPriority = 'P0' | 'P1' | 'P2' | 'P3';
export type PrioritySource = 'AI' | 'USER';
export type ScenarioConfidence = 'HIGH' | 'MEDIUM' | 'LOW';
export type GeneratedBy = 'AI' | 'MANUAL';

export interface ScenarioSummary {
  id: string;
  title: string;
  module: string | null;
  type: ScenarioType;
  priority: ScenarioPriority;
  prioritySource: PrioritySource;
  status: ScenarioStatus;
  confidence: ScenarioConfidence | null;
  generatedBy: GeneratedBy;
  sourceFilePath: string | null;
  version: number;
  createdAt: string;
  updatedAt: string;
}

export interface PagedResponse<T> {
  items: T[];
  page: number;
  size: number;
  total: number;
  totalPages: number;
}

export interface ScenarioListQuery {
  module?: string;
  status?: ScenarioStatus[];
  type?: ScenarioType[];
  generatedBy?: GeneratedBy;
  search?: string;
  page?: number;
  size?: number;
}

function toQuery(q: ScenarioListQuery): string {
  const params = new URLSearchParams();
  if (q.module) params.set('module', q.module);
  if (q.search) params.set('search', q.search);
  if (q.generatedBy) params.set('generatedBy', q.generatedBy);
  if (q.status && q.status.length > 0) {
    for (const s of q.status) params.append('status', s);
  }
  if (q.type && q.type.length > 0) {
    for (const t of q.type) params.append('type', t);
  }
  params.set('page', String(q.page ?? 0));
  params.set('size', String(q.size ?? 20));
  return params.toString();
}

export interface ScenarioDetail {
  id: string;
  title: string;
  description: string | null;
  module: string | null;
  type: ScenarioType;
  priority: ScenarioPriority;
  prioritySource: PrioritySource;
  prioritySignals: string[] | null;
  status: ScenarioStatus;
  confidence: ScenarioConfidence | null;
  confidenceReason: string | null;
  sourceFilePath: string | null;
  sourceFunction: string | null;
  generatedBy: GeneratedBy;
  parentScenarioId: string | null;
  version: number;
  pipelineRunId: string | null;
  createdBy: string;
  createdAt: string;
  updatedAt: string;
}

export interface ScenarioUpdateRequest {
  title?: string;
  description?: string;
  module?: string;
  type?: ScenarioType;
  priority?: ScenarioPriority;
  status?: ScenarioStatus;
  sourceFilePath?: string;
  sourceFunction?: string;
}

export interface CodeMapSummary {
  moduleCount: number;
  endpointCount: number;
  componentCount: number;
  mock: boolean;
}

export interface ScenarioGenerateResponse {
  userActionId: string;
  scenariosCreated: number;
  codeMap: CodeMapSummary;
  scenarios: ScenarioSummary[];
}

export interface ScenarioGenerateRequest {
  sourceUploadId: string;
  targetModule?: string;
}

export const scenariosApi = {
  list: (query: ScenarioListQuery = {}) =>
    api.get<PagedResponse<ScenarioSummary>>(`/scenarios?${toQuery(query)}`),

  get: (id: string) => api.get<ScenarioDetail>(`/scenarios/${id}`),

  update: (id: string, patch: ScenarioUpdateRequest) =>
    api.patch<ScenarioDetail>(`/scenarios/${id}`, patch),

  generate: (req: ScenarioGenerateRequest) =>
    api.post<ScenarioGenerateResponse>('/scenarios/generate', req),
};
