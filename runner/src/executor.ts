/**
 * Per-execution Playwright runner. Writes the spec + a minimal config to a
 * temp workspace, spawns `npx playwright test`, captures stdout + exit code,
 * and uploads artifacts to MinIO. Synchronous wrt the HTTP caller — the
 * BE awaits the final result and writes it to test_executions/test_results.
 */

import { spawn } from 'node:child_process';
import { mkdir, mkdtemp, rm, writeFile } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join, resolve as pathResolve } from 'node:path';
import pino from 'pino';

import { convertJsonToSpec, ConvertError } from './converter.js';
import { type RunnerEnv } from './config.js';
import { uploadExecutionArtifacts, type UploadedArtifact } from './artifacts.js';
import { parseReportFile, type ParsedTest } from './report.js';
import { publishEvent } from './eventPublisher.js';

const log = pino({ name: 'executor' });

export interface ExecuteResult {
  status: 'PASSED' | 'FAILED' | 'ERROR';
  durationMs: number;
  stdout: string;
  stderr: string;
  /** True when the conversion+validation step rejected the payload — caller may want a different DB status. */
  validationFailed?: boolean;
  validationIssues?: string[];
  artifacts: UploadedArtifact[];
  /** Per-test outcomes parsed from Playwright's JSON reporter. Empty when
   *  the report is missing/malformed; backend then falls back to mirroring
   *  the top-level status to a single test_result row. */
  tests: ParsedTest[];
  /** Path of the generated .spec.ts inside the workspace (kept for debugging; cleaned after upload). */
  specPath: string;
  /** Workspace dir used for this run. Cleaned up unless RUNNER_KEEP_WORKSPACE=true. */
  workspaceDir: string;
}

export interface ExecuteContext {
  executionId: string;
  payload: unknown;
  env: RunnerEnv;
}

export async function runOne(ctx: ExecuteContext): Promise<ExecuteResult> {
  const startedAt = Date.now();

  // Phase 2 Sprint 4: announce work-start so the FE can flip QUEUED →
  // RUNNING immediately rather than waiting for its 2s poll. Failure
  // to publish never blocks the run.
  void publishEvent({
    type: 'started',
    executionId: ctx.executionId,
    timestamp: new Date().toISOString(),
  });

  const baseRoot =
    ctx.env.workspaceRoot && ctx.env.workspaceRoot.length > 0
      ? ctx.env.workspaceRoot
      : tmpdir();
  await mkdir(baseRoot, { recursive: true });
  const workspaceDir = await mkdtemp(join(baseRoot, `nova-run-${ctx.executionId}-`));
  const specPath = join(workspaceDir, 'test.spec.ts');
  const configPath = join(workspaceDir, 'playwright.config.ts');

  let spec: string;
  try {
    spec = convertJsonToSpec(ctx.payload, { strictSchema: true });
  } catch (err) {
    if (err instanceof ConvertError) {
      log.warn({ executionId: ctx.executionId, issues: err.issues }, 'payload validation failed');
      void publishEvent({
        type: 'validation_failed',
        executionId: ctx.executionId,
        timestamp: new Date().toISOString(),
        elapsedMs: Date.now() - startedAt,
        issues: err.issues,
      });
      return {
        status: 'ERROR',
        durationMs: Date.now() - startedAt,
        stdout: '',
        stderr: `Validation failed: ${err.issues.join('; ')}`,
        validationFailed: true,
        validationIssues: err.issues,
        artifacts: [],
        tests: [],
        specPath,
        workspaceDir,
      };
    }
    throw err;
  }

  await writeFile(specPath, spec, 'utf-8');
  await writeFile(configPath, buildPlaywrightConfig(ctx.env), 'utf-8');

  const exec = await runPlaywright(workspaceDir, ctx.env);
  const durationMs = Date.now() - startedAt;
  const finalStatus = exec.exitCode === 0 ? 'PASSED' : 'FAILED';

  // Phase 2 Sprint 4: emit a `playwright_finished` checkpoint between
  // process exit and artifact upload so the FE can show "uploading
  // artifacts..." while MinIO writes happen. The final `finished`
  // event still fires after artifact upload below.
  void publishEvent({
    type: 'playwright_finished',
    executionId: ctx.executionId,
    timestamp: new Date().toISOString(),
    elapsedMs: durationMs,
    status: finalStatus,
  });

  // Parse per-test results BEFORE artifact cleanup so report.json is still on disk.
  const tests = await parseReportFile(workspaceDir);

  let artifacts: UploadedArtifact[] = [];
  if (ctx.env.captureScreenshots) {
    artifacts = await uploadExecutionArtifacts(ctx.executionId, workspaceDir);
  }

  if ((process.env.RUNNER_KEEP_WORKSPACE ?? '').toLowerCase() !== 'true') {
    await rm(workspaceDir, { recursive: true, force: true }).catch(() => {});
  }

  void publishEvent({
    type: 'finished',
    executionId: ctx.executionId,
    timestamp: new Date().toISOString(),
    elapsedMs: Date.now() - startedAt,
    status: finalStatus,
    artifactCount: artifacts.length,
    testCount: tests.length,
  });

  return {
    status: finalStatus,
    durationMs,
    stdout: exec.stdout,
    stderr: exec.stderr,
    artifacts,
    tests,
    specPath,
    workspaceDir,
  };
}

// ---------------------------------------------------------------------------

function buildPlaywrightConfig(env: RunnerEnv): string {
  return `import { defineConfig } from '@playwright/test';

export default defineConfig({
  testDir: '.',
  timeout: ${env.testTimeoutMs},
  retries: 0,
  reporter: [['list'], ['json', { outputFile: 'report.json' }]],
  use: {
    headless: ${env.headless ? 'true' : 'false'},
    actionTimeout: ${env.actionTimeoutMs},
    viewport: { width: ${env.viewportWidth}, height: ${env.viewportHeight} },
    screenshot: 'only-on-failure',
    trace: 'retain-on-failure',
    video: 'retain-on-failure',
  },
  projects: [
    {
      name: '${env.browser}',
      use: { browserName: '${env.browser}' },
    },
  ],
});
`;
}

interface PlaywrightExec {
  exitCode: number;
  stdout: string;
  stderr: string;
}

async function runPlaywright(cwd: string, env: RunnerEnv): Promise<PlaywrightExec> {
  return new Promise((resolve) => {
    const playwrightCli = pathResolve(
      process.cwd(),
      'node_modules',
      '.bin',
      process.platform === 'win32' ? 'playwright.cmd' : 'playwright',
    );
    const proc = spawn(playwrightCli, ['test', '--config', './playwright.config.ts'], {
      cwd,
      env: { ...process.env, CI: '1' },
      shell: false,
    });
    let stdout = '';
    let stderr = '';
    proc.stdout.on('data', (chunk: Buffer) => (stdout += chunk.toString()));
    proc.stderr.on('data', (chunk: Buffer) => (stderr += chunk.toString()));
    proc.on('error', (err) => {
      log.error({ err }, 'playwright spawn failed');
      resolve({ exitCode: 1, stdout, stderr: `${stderr}\n${err.message}` });
    });
    proc.on('close', (code) => {
      // Cap log size so we don't blow up the response.
      const cap = (s: string) => (s.length > 200_000 ? s.slice(0, 200_000) + '\n…(truncated)' : s);
      resolve({ exitCode: code ?? 1, stdout: cap(stdout), stderr: cap(stderr) });
    });
    // Kill after env.testTimeoutMs + slack so a hanging browser can't pin the runner.
    setTimeout(() => {
      try {
        proc.kill('SIGKILL');
      } catch {
        /* already gone */
      }
    }, env.testTimeoutMs + 30_000);
  });
}
