/**
 * Phase 2 Sprint 4: Redis pub/sub for execution lifecycle events.
 *
 * Channel layout:  runs:{executionId}
 *
 * Each message is a JSON object:
 *   { type, executionId, timestamp, ... payload }
 *
 * Backend SSE bridge (`ExecutionEventStreamController`) subscribes to
 * the same channel and forwards messages to the FE via
 * `text/event-stream`. The runner is fire-and-forget: a Redis outage
 * never fails an execution — we just lose live updates and the FE
 * polling fallback kicks in.
 */

import IORedis, { type Redis } from 'ioredis';
import pino from 'pino';

const log = pino({ name: 'event-publisher' });

let _client: Redis | null = null;

function client(): Redis {
  if (_client) return _client;
  _client = new IORedis({
    host: process.env.REDIS_HOST ?? 'localhost',
    port: Number(process.env.REDIS_PORT ?? 6379),
    password: process.env.REDIS_PASSWORD || undefined,
    // Don't crash the runner on Redis startup race — let publish fail
    // and the publisher's catch handler logs a warning.
    lazyConnect: true,
    maxRetriesPerRequest: 1,
    enableOfflineQueue: false,
  });
  _client.on('error', (err) => {
    log.warn({ err: String(err) }, 'redis publisher error');
  });
  return _client;
}

export type ExecutionEventType =
  | 'started'
  | 'validation_failed'
  | 'playwright_finished'
  | 'finished';

export interface ExecutionEvent {
  type: ExecutionEventType;
  executionId: string;
  /** ISO 8601 UTC instant. */
  timestamp: string;
  /** Total elapsed ms since runOne() start, when known. */
  elapsedMs?: number;
  /** Final status — only present on `finished`. */
  status?: 'PASSED' | 'FAILED' | 'ERROR';
  /** Number of artifacts uploaded — only on `finished`. */
  artifactCount?: number;
  /** Per-test summary count — only on `finished`. */
  testCount?: number;
  /** Validation issue list — only on `validation_failed`. */
  issues?: string[];
}

export async function publishEvent(event: ExecutionEvent): Promise<void> {
  try {
    const channel = `runs:${event.executionId}`;
    const c = client();
    if (c.status === 'wait' || c.status === 'end') {
      // lazy-connect kicks in on first command; explicitly connect so
      // the very first publish doesn't race with the connection.
      await c.connect().catch(() => {
        /* connect() is idempotent — it can throw "already connecting" */
      });
    }
    await c.publish(channel, JSON.stringify(event));
  } catch (err) {
    log.warn({ err: String(err), executionId: event.executionId, type: event.type },
      'redis publish failed — FE polling fallback will pick up state');
  }
}

/** Best-effort cleanup for graceful shutdown. */
export async function closePublisher(): Promise<void> {
  if (!_client) return;
  try {
    await _client.quit();
  } catch {
    /* already disconnected */
  }
  _client = null;
}
