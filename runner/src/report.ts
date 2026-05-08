/**
 * Parser for Playwright Test JSON reporter output.
 *
 * The runner config writes `report.json` next to the spec via:
 *   reporter: [['list'], ['json', { outputFile: 'report.json' }]]
 *
 * This module reads that file and flattens it into a list of per-test
 * rows the backend can persist into `test_results`. Phase 2 Sprint 1
 * replaces the "mirror overall status to every test" PoC behavior.
 *
 * Playwright's JSON shape (abridged):
 *   { suites: [
 *       { title, specs: [
 *           { title, ok, tests: [
 *               { results: [
 *                   { status: 'passed' | 'failed' | 'timedOut' | 'skipped' | 'interrupted',
 *                     duration: ms,
 *                     error: { message, stack }?,
 *                     errors: [...]?,
 *                     attachments: [{ name, path, contentType }]
 *                   }
 *               ]}
 *           ]}
 *       ]},
 *       // suites can nest arbitrarily — we walk recursively
 *     ]
 *   }
 */

import { readFile } from 'node:fs/promises';
import { basename, join } from 'node:path';
import pino from 'pino';

const log = pino({ name: 'report-parser' });

export type ParsedTestStatus = 'PASSED' | 'FAILED' | 'SKIPPED' | 'ERROR';

export interface ParsedTest {
  /** Concatenated suite path + spec title for human display. */
  name: string;
  status: ParsedTestStatus;
  durationMs: number;
  /** First error message (Playwright can record multiple retries). */
  errorMessage: string | null;
  /** Filenames of attachments produced for this test, used to correlate
   *  with uploaded MinIO artifacts by basename. */
  attachmentBasenames: string[];
  /** 1-based step index where the test failed, when Playwright reports it. */
  failedStepOrder: number | null;
}

interface RawAttachment {
  name?: string;
  path?: string;
  contentType?: string;
}

interface RawResult {
  status?: string;
  duration?: number;
  error?: { message?: string; stack?: string };
  errors?: Array<{ message?: string }>;
  attachments?: RawAttachment[];
  retry?: number;
}

interface RawTest {
  results?: RawResult[];
}

interface RawSpec {
  title?: string;
  ok?: boolean;
  tests?: RawTest[];
}

interface RawSuite {
  title?: string;
  specs?: RawSpec[];
  suites?: RawSuite[];
}

interface RawReport {
  suites?: RawSuite[];
}

/**
 * Read `report.json` from the workspace and return a flat list of test
 * outcomes. Returns an empty array (with a warning logged) when the file
 * is missing or unparseable so the caller can fall back to top-level
 * status mirroring without crashing.
 */
export async function parseReportFile(workspaceDir: string): Promise<ParsedTest[]> {
  const path = join(workspaceDir, 'report.json');
  let raw: string;
  try {
    raw = await readFile(path, 'utf-8');
  } catch (err) {
    log.warn({ err: String(err), path }, 'report.json missing — falling back to top-level status');
    return [];
  }
  let parsed: RawReport;
  try {
    parsed = JSON.parse(raw) as RawReport;
  } catch (err) {
    log.warn({ err: String(err), path }, 'report.json malformed — falling back');
    return [];
  }
  const out: ParsedTest[] = [];
  for (const suite of parsed.suites ?? []) {
    walkSuite(suite, [], out);
  }
  return out;
}

function walkSuite(suite: RawSuite, ancestry: string[], out: ParsedTest[]): void {
  const here = suite.title ? [...ancestry, suite.title] : ancestry;
  for (const spec of suite.specs ?? []) {
    const specTitle = spec.title ?? '(unnamed test)';
    const fullName = [...here, specTitle].filter(Boolean).join(' › ');
    // A spec contains 1+ "tests" (one per project), each with 1+ "results"
    // (one per attempt). We pick the LAST result so retries land correctly.
    const lastResult = pickLastResult(spec.tests ?? []);
    if (!lastResult) {
      out.push({
        name: fullName,
        status: 'SKIPPED',
        durationMs: 0,
        errorMessage: null,
        attachmentBasenames: [],
        failedStepOrder: null,
      });
      continue;
    }
    out.push({
      name: fullName,
      status: mapStatus(lastResult.status),
      durationMs: typeof lastResult.duration === 'number' ? lastResult.duration : 0,
      errorMessage: pickErrorMessage(lastResult),
      attachmentBasenames: (lastResult.attachments ?? [])
        .map((a) => (a.path ? basename(a.path) : null))
        .filter((p): p is string => !!p),
      failedStepOrder: extractStepOrder(lastResult),
    });
  }
  for (const child of suite.suites ?? []) walkSuite(child, here, out);
}

function pickLastResult(tests: RawTest[]): RawResult | null {
  // Prefer the latest (highest retry index) result across all tests in the spec.
  let best: RawResult | null = null;
  let bestRetry = -1;
  for (const t of tests) {
    for (const r of t.results ?? []) {
      const retry = typeof r.retry === 'number' ? r.retry : 0;
      if (retry >= bestRetry) {
        best = r;
        bestRetry = retry;
      }
    }
  }
  return best;
}

function mapStatus(s: string | undefined): ParsedTestStatus {
  switch ((s ?? '').toLowerCase()) {
    case 'passed':
      return 'PASSED';
    case 'failed':
    case 'timedout':
      return 'FAILED';
    case 'skipped':
      return 'SKIPPED';
    default:
      return 'ERROR';
  }
}

function pickErrorMessage(r: RawResult): string | null {
  if (r.error?.message) return r.error.message;
  if (r.errors && r.errors.length > 0 && r.errors[0]?.message) return r.errors[0].message;
  return null;
}

function extractStepOrder(r: RawResult): number | null {
  // Playwright doesn't surface a 1-based step index directly. Heuristic:
  // count "step:" entries in the error stack — each await step.* logs one.
  // Empty stack means no granular info; return null.
  const stack = r.error?.stack ?? '';
  if (!stack) return null;
  const matches = stack.match(/at\s+(?:Page|Locator|Frame)\.[a-zA-Z_]+/g);
  return matches && matches.length > 0 ? matches.length : null;
}
