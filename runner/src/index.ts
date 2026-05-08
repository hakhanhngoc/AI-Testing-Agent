/**
 * NOVA Playwright Runner — HTTP entry point.
 *
 * Receives Playwright JSON payloads (schema v0.1), converts to .spec.ts,
 * executes via Playwright, returns final status to the BE which is
 * responsible for persisting test_executions / test_results rows.
 *
 * For Sprint 3 the call is synchronous: BE awaits the runner response.
 * Async dispatch + Redis pub/sub progress can be layered on later.
 */

import Fastify from 'fastify';
import pino from 'pino';
import { z } from 'zod';

import { loadDefaults, mergeEnv, type RunnerEnv } from './config.js';
import { runOne } from './executor.js';

const log = pino({
  level: process.env.LOG_LEVEL ?? 'info',
  transport: process.env.NODE_ENV !== 'production' ? { target: 'pino-pretty' } : undefined,
});

const app = Fastify({ logger: log });

const PORT = Number(process.env.RUNNER_PORT ?? 3100);

// ---------------------------------------------------------------------------
// Health
// ---------------------------------------------------------------------------
app.get('/health', async () => ({ status: 'ok', version: '0.1.0' }));

// ---------------------------------------------------------------------------
// Execute endpoint
// ---------------------------------------------------------------------------
const RunnerEnvSchema = z
  .object({
    browser: z.enum(['chromium', 'firefox', 'webkit']).optional(),
    headless: z.boolean().optional(),
    viewportWidth: z.number().int().positive().optional(),
    viewportHeight: z.number().int().positive().optional(),
    testTimeoutMs: z.number().int().positive().optional(),
    actionTimeoutMs: z.number().int().positive().optional(),
    captureScreenshots: z.boolean().optional(),
  })
  .optional();

const ExecuteRequest = z.object({
  executionId: z.string().uuid(),
  userActionId: z.string().uuid(),
  mode: z.enum(['silent', 'recorded']).default('silent'),
  payload: z.record(z.unknown()),
  runnerEnv: RunnerEnvSchema,
});

app.post('/execute', async (request, reply) => {
  const parsed = ExecuteRequest.safeParse(request.body);
  if (!parsed.success) {
    return reply.status(400).send({ error: 'invalid_payload', details: parsed.error.issues });
  }
  const body = parsed.data;
  const env: RunnerEnv = mergeEnv(loadDefaults(), body.runnerEnv as Partial<RunnerEnv> | undefined);

  log.info(
    { executionId: body.executionId, mode: body.mode, browser: env.browser },
    'execute starting',
  );

  try {
    const result = await runOne({
      executionId: body.executionId,
      payload: body.payload,
      env,
    });
    log.info(
      {
        executionId: body.executionId,
        status: result.status,
        durationMs: result.durationMs,
        artifacts: result.artifacts.length,
      },
      'execute finished',
    );
    return reply.send({
      executionId: body.executionId,
      status: result.status,
      durationMs: result.durationMs,
      stdout: result.stdout,
      stderr: result.stderr,
      validationFailed: result.validationFailed ?? false,
      validationIssues: result.validationIssues ?? [],
      artifacts: result.artifacts,
      tests: result.tests,
    });
  } catch (err) {
    log.error({ err, executionId: body.executionId }, 'execute crashed');
    return reply.status(500).send({
      executionId: body.executionId,
      status: 'ERROR',
      error: err instanceof Error ? err.message : String(err),
    });
  }
});

// ---------------------------------------------------------------------------
// Start
// ---------------------------------------------------------------------------
app.listen({ host: '0.0.0.0', port: PORT }, (err) => {
  if (err) {
    log.error({ err }, 'failed to start runner');
    process.exit(1);
  }
  log.info(`nova-runner listening on :${PORT}`);
});
