import { api } from './client';

export type LlmProvider = 'ANTHROPIC' | 'GOOGLE_VERTEX' | 'MOCK';

export interface LlmAgentConfig {
  provider: LlmProvider;
  model: string;
  temperature: number;
  maxOutputTokens: number;
  timeoutSeconds: number;
}

export interface ProviderStatus {
  configured: boolean;
  detail: string;
}

export interface LlmConfig {
  mockMode: boolean;
  agents: Record<string, LlmAgentConfig>;
  providerStatus: Record<string, ProviderStatus>;
}

export interface TestLlmResponse {
  success: boolean;
  agent: string;
  provider: string | null;
  model: string | null;
  inputTokens: number | null;
  outputTokens: number | null;
  durationMs: number | null;
  errorCode: string | null;
  errorMessage: string | null;
}

export const AGENT_ORDER: Array<keyof LlmConfig['agents']> = [
  'A1',
  'A2_scenario',
  'A2_testcase',
  'A3',
  'A4',
];

export const AGENT_LABELS: Record<string, string> = {
  A1: 'A1 · Source Code Analyzer',
  A2_scenario: 'A2 · Scenario Generator',
  A2_testcase: 'A2 · Test Case Generator',
  A3: 'A3 · Playwright JSON Generator',
  A4: 'A4 · Code Fix Suggestion',
};

export interface RunnerConfig {
  maxConcurrentRuns: number;
  outputDirectory: string;
  webhookUrl: string | null;
  /** US-4.10 per-run env defaults. Filled in by the backend when not set. */
  browser?: 'chromium' | 'firefox' | 'webkit' | null;
  headless?: boolean | null;
  viewportWidth?: number | null;
  viewportHeight?: number | null;
  testTimeoutMs?: number | null;
  actionTimeoutMs?: number | null;
  captureScreenshots?: boolean | null;
}

export const settingsApi = {
  getLlm: () => api.get<LlmConfig>('/settings/llm'),

  updateLlm: (body: { agents: Record<string, LlmAgentConfig> }) =>
    api.patch<LlmConfig>('/settings/llm', body),

  testLlm: (agent: string) =>
    api.post<TestLlmResponse>('/settings/llm/test', { agent }),

  getRunner: () => api.get<RunnerConfig>('/settings/runner'),

  updateRunner: (body: RunnerConfig) =>
    api.patch<RunnerConfig>('/settings/runner', body),
};
