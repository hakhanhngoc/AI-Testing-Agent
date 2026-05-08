import { api, ApiError } from './client';

export type CodeFixStatus = 'SUGGESTED' | 'ACCEPTED' | 'REJECTED';
export type FailureCategory =
  | 'ASSERTION'
  | 'RUNTIME'
  | 'TIMEOUT'
  | 'SELECTOR_NOT_FOUND'
  | 'OTHER';

export interface CodeFixSummary {
  id: string;
  testResultId: string | null;
  sourceFilePath: string;
  lineRangeStart: number | null;
  lineRangeEnd: number | null;
  failureCategory: FailureCategory | null;
  status: CodeFixStatus;
  createdAt: string;
}

export interface CodeFixDetail {
  id: string;
  testResultId: string | null;
  sourceFilePath: string;
  lineRangeStart: number | null;
  lineRangeEnd: number | null;
  failureCategory: FailureCategory | null;
  originalCode: string;
  suggestedCode: string;
  explanation: string | null;
  patchContent: string | null;
  status: CodeFixStatus;
  rejectedReason: string | null;
  decidedBy: string | null;
  decidedAt: string | null;
  createdAt: string;
}

export interface CodeFixDecisionRequest {
  status: 'ACCEPTED' | 'REJECTED';
  rejectedReason?: string;
}

export const fixesApi = {
  /** Returns the latest suggestion for a test result, or null when none exists yet. */
  latestForTestResult: async (testResultId: string): Promise<CodeFixDetail | null> => {
    try {
      // 204 → client returns undefined; any 4xx → throw. Normalize both to null.
      const result = await api.get<CodeFixDetail | undefined>(
        `/fixes/by-test-result/${testResultId}`,
      );
      return result ?? null;
    } catch (e) {
      if (e instanceof ApiError && e.status === 404) return null;
      throw e;
    }
  },

  byExecution: (executionId: string) =>
    api.get<CodeFixSummary[]>(`/fixes/by-execution/${executionId}`),

  get: (id: string) => api.get<CodeFixDetail>(`/fixes/${id}`),

  /** Generates a fresh suggestion. Auto-trigger on first call, RETRY on subsequent. */
  generate: (testResultId: string) =>
    api.post<CodeFixDetail>(`/fixes/generate?testResultId=${testResultId}`, undefined),

  decide: (id: string, body: CodeFixDecisionRequest) =>
    api.patch<CodeFixDetail>(`/fixes/${id}`, body),

  /**
   * Trigger browser download of the unified diff. Bypasses the api wrapper
   * because the response is text/plain, not JSON.
   */
  downloadPatch: async (id: string) => {
    const baseUrl = import.meta.env.VITE_API_BASE_URL ?? '/api';
    const res = await fetch(`${baseUrl}/fixes/${id}/patch`, {
      credentials: 'include',
    });
    if (!res.ok) throw new Error(`Download failed (${res.status})`);
    const blob = await res.blob();
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = `nova-fix-${id}.patch`;
    document.body.appendChild(a);
    a.click();
    document.body.removeChild(a);
    URL.revokeObjectURL(url);
  },
};
