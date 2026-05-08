/**
 * Runner environment config (US-4.10). Defaults come from process.env;
 * each /execute request can override per-run via {@code runnerEnv} body.
 */

export interface RunnerEnv {
  browser: 'chromium' | 'firefox' | 'webkit';
  headless: boolean;
  viewportWidth: number;
  viewportHeight: number;
  /** Default test timeout (ms) per Playwright run. */
  testTimeoutMs: number;
  /** Default action timeout (ms) per locator action. */
  actionTimeoutMs: number;
  /** Workspace root where per-execution dirs are created. */
  workspaceRoot: string;
  /** When true, screenshots from steps are kept in workspace + uploaded. */
  captureScreenshots: boolean;
}

export function loadDefaults(): RunnerEnv {
  return {
    browser:
      (process.env.RUNNER_BROWSER as RunnerEnv['browser']) ?? 'chromium',
    headless: (process.env.RUNNER_HEADLESS ?? 'true').toLowerCase() !== 'false',
    viewportWidth: Number(process.env.RUNNER_VIEWPORT_W ?? 1280),
    viewportHeight: Number(process.env.RUNNER_VIEWPORT_H ?? 720),
    testTimeoutMs: Number(process.env.RUNNER_TEST_TIMEOUT_MS ?? 60_000),
    actionTimeoutMs: Number(process.env.RUNNER_ACTION_TIMEOUT_MS ?? 15_000),
    workspaceRoot:
      process.env.RUNNER_WORKSPACE_ROOT ??
      // OS-neutral default — uses os.tmpdir() at use-site
      '',
    captureScreenshots:
      (process.env.RUNNER_CAPTURE_SCREENSHOTS ?? 'true').toLowerCase() !== 'false',
  };
}

export function mergeEnv(
  defaults: RunnerEnv,
  override: Partial<RunnerEnv> | undefined,
): RunnerEnv {
  if (!override) return defaults;
  return {
    ...defaults,
    ...Object.fromEntries(
      Object.entries(override).filter(([, v]) => v !== undefined),
    ),
  };
}
