import { api } from './client';
import type { ScenarioGenerateResponse } from './scenarios';
import type { TestCaseGenerateResponse } from './testcases';
import type { PlaywrightGenerateResponse } from './playwright';
import type { ExecutionDetail } from './executions';

export interface FullPipelineRequest {
  sourceUploadId: string;
  targetModule?: string;
  baseUrl: string;
}

export interface FullPipelineResponse {
  complete: boolean;
  stoppedReason: string | null;
  scenarios: ScenarioGenerateResponse | null;
  testCases: TestCaseGenerateResponse | null;
  playwright: PlaywrightGenerateResponse | null;
  execution: ExecutionDetail | null;
  stages: string[];
}

export const pipelineApi = {
  runFull: (req: FullPipelineRequest) =>
    api.post<FullPipelineResponse>('/pipeline/run-full', req),
};
