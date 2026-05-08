/**
 * Converter: Playwright JSON (schema v0.1) -> Playwright Test .spec.ts source.
 *
 * Contract: docs/playwright-json-schema-v0.1.json
 *
 * Selector resolution per schema:
 *   - selectorStrategy=testid -> page.getByTestId(selector)
 *   - selectorStrategy=role   -> page.getByRole(role, { name })
 *   - selectorStrategy=label  -> page.getByLabel(selector)
 *   - selectorStrategy=text   -> page.getByText(selector)
 *   - selectorStrategy=css    -> page.locator(selector)
 *   - selectorStrategy=xpath  -> page.locator(`xpath=${selector}`)
 *
 * The converter is deterministic — same input always emits same output —
 * so golden fixture regression tests are stable.
 */

import Ajv, { type ValidateFunction } from 'ajv';
import addFormats from 'ajv-formats';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { dirname, resolve as pathResolve } from 'node:path';

export interface ConvertOptions {
  /** When true (default), validate against the v0.1 JSON Schema before emitting. */
  strictSchema?: boolean;
  /** Inject this URL as test.use({ baseURL }) — overrides payload.baseUrl. */
  overrideBaseUrl?: string;
}

interface PlaywrightStep {
  action: string;
  selector?: string;
  selectorStrategy?: 'testid' | 'role' | 'label' | 'text' | 'css' | 'xpath';
  role?: string;
  name?: string;
  value?: string;
  target?: string;
  expected?: string | number | boolean;
  attribute?: string;
  timeout?: number;
  description?: string;
}

interface PlaywrightTest {
  name: string;
  description?: string;
  tags?: string[];
  preconditions?: PlaywrightStep[];
  steps: PlaywrightStep[];
}

interface PlaywrightPayload {
  schemaVersion: '0.1';
  testSuite: string;
  description?: string;
  baseUrl: string;
  timeout?: number;
  navigationTimeout?: number;
  viewport?: { width?: number; height?: number };
  browser?: 'chromium' | 'firefox' | 'webkit';
  retries?: number;
  tests: PlaywrightTest[];
}

// Lazy-initialized validator. Schema lives on disk relative to this file's
// runtime location (dist/ at deploy, src/ at dev with tsx).
let _validator: ValidateFunction<PlaywrightPayload> | null = null;
function getValidator(): ValidateFunction<PlaywrightPayload> {
  if (_validator) return _validator;
  const ajv = new Ajv({ allErrors: true, strict: false });
  addFormats(ajv);
  // Walk up to find docs/playwright-json-schema-v0.1.json regardless of
  // whether we're running from src/ (tsx) or dist/ (node).
  const schemaPath = locateSchema();
  const raw = readFileSync(schemaPath, 'utf-8');
  const schema = JSON.parse(raw);
  _validator = ajv.compile<PlaywrightPayload>(schema);
  return _validator;
}

function locateSchema(): string {
  const here = dirname(fileURLToPath(import.meta.url));
  // Try a few candidates: monorepo root from src/, dist/, or sibling docs/.
  const candidates = [
    pathResolve(here, '../../docs/playwright-json-schema-v0.1.json'),
    pathResolve(here, '../../../docs/playwright-json-schema-v0.1.json'),
    pathResolve(here, '../docs/playwright-json-schema-v0.1.json'),
  ];
  for (const c of candidates) {
    try {
      readFileSync(c, 'utf-8');
      return c;
    } catch {
      /* keep searching */
    }
  }
  throw new Error(
    `playwright-json-schema-v0.1.json not found in: ${candidates.join(', ')}`,
  );
}

export class ConvertError extends Error {
  constructor(message: string, public readonly issues: string[] = []) {
    super(message);
    this.name = 'ConvertError';
  }
}

export function convertJsonToSpec(
  payload: unknown,
  options: ConvertOptions = {},
): string {
  if (options.strictSchema !== false) {
    const validate = getValidator();
    if (!validate(payload)) {
      const issues = (validate.errors ?? []).map(
        (e) => `${e.instancePath || '/'} ${e.message ?? 'invalid'}`,
      );
      throw new ConvertError('Payload failed v0.1 schema validation', issues);
    }
  }
  const p = payload as PlaywrightPayload;
  const baseUrl = options.overrideBaseUrl ?? p.baseUrl;

  const lines: string[] = [];
  lines.push(`// AUTO-GENERATED from Playwright JSON v${p.schemaVersion}`);
  lines.push(`// Suite: ${p.testSuite}`);
  if (p.description) lines.push(`// ${escapeComment(p.description)}`);
  lines.push(`import { test, expect } from '@playwright/test';`);
  lines.push('');
  lines.push(`test.use({ baseURL: ${json(baseUrl)} });`);
  if (p.viewport?.width && p.viewport?.height) {
    lines.push(
      `test.use({ viewport: { width: ${p.viewport.width}, height: ${p.viewport.height} } });`,
    );
  }
  if (typeof p.retries === 'number' && p.retries > 0) {
    lines.push(`test.describe.configure({ retries: ${p.retries} });`);
  }
  lines.push('');
  lines.push(`test.describe(${json(p.testSuite)}, () => {`);

  for (const t of p.tests) {
    if (t.tags && t.tags.length > 0) {
      lines.push(`  // tags: ${t.tags.join(', ')}`);
    }
    if (t.description) lines.push(`  // ${escapeComment(t.description)}`);
    lines.push(`  test(${json(t.name)}, async ({ page }) => {`);
    if (p.timeout) lines.push(`    test.setTimeout(${p.timeout});`);

    if (t.preconditions && t.preconditions.length > 0) {
      lines.push(`    // preconditions`);
      t.preconditions.forEach((step, i) => {
        for (const ln of emitStep(step, { stepIndex: i + 1, kind: 'pre' }))
          lines.push(`    ${ln}`);
      });
    }
    t.steps.forEach((step, i) => {
      for (const ln of emitStep(step, { stepIndex: i + 1, kind: 'step' }))
        lines.push(`    ${ln}`);
    });

    lines.push(`  });`);
    lines.push('');
  }
  lines.push(`});`);
  lines.push('');
  return lines.join('\n');
}

// ---------------------------------------------------------------------------

interface EmitContext {
  stepIndex: number;
  kind: 'step' | 'pre';
}

function emitStep(step: PlaywrightStep, ctx?: EmitContext): string[] {
  const out: string[] = [];
  if (step.description) out.push(`// ${escapeComment(step.description)}`);
  switch (step.action) {
    case 'goto':
      out.push(`await page.goto(${json(step.target ?? '/')}${timeoutOpt(step)});`);
      break;
    case 'click':
      out.push(`await ${locator(step)}.click(${timeoutOptObj(step)});`);
      break;
    case 'dblclick':
      out.push(`await ${locator(step)}.dblclick(${timeoutOptObj(step)});`);
      break;
    case 'fill':
      out.push(`await ${locator(step)}.fill(${json(step.value ?? '')}${timeoutOpt(step)});`);
      break;
    case 'select':
      out.push(`await ${locator(step)}.selectOption(${json(step.value ?? '')});`);
      break;
    case 'check':
      out.push(`await ${locator(step)}.check();`);
      break;
    case 'uncheck':
      out.push(`await ${locator(step)}.uncheck();`);
      break;
    case 'hover':
      out.push(`await ${locator(step)}.hover();`);
      break;
    case 'press':
      if (step.selector || step.role) {
        out.push(`await ${locator(step)}.press(${json(step.value ?? '')});`);
      } else {
        out.push(`await page.keyboard.press(${json(step.value ?? '')});`);
      }
      break;
    case 'wait':
      out.push(`await page.waitForTimeout(${Number(step.value ?? step.timeout ?? 1000)});`);
      break;
    case 'wait_for_selector':
      out.push(`await ${locator(step)}.waitFor(${timeoutOptObj(step)});`);
      break;
    case 'wait_for_url':
      out.push(
        `await page.waitForURL(${json(step.target ?? '**/*')}${timeoutOpt(step)});`,
      );
      break;
    case 'assert_url':
      out.push(`await expect(page).toHaveURL(${json(step.expected ?? '')});`);
      break;
    case 'assert_visible':
      out.push(`await expect(${locator(step)}).toBeVisible(${timeoutOptObj(step)});`);
      break;
    case 'assert_hidden':
      out.push(`await expect(${locator(step)}).toBeHidden(${timeoutOptObj(step)});`);
      break;
    case 'assert_text':
      out.push(`await expect(${locator(step)}).toHaveText(${json(step.expected ?? '')});`);
      break;
    case 'assert_value':
      out.push(`await expect(${locator(step)}).toHaveValue(${json(step.expected ?? '')});`);
      break;
    case 'assert_count':
      out.push(`await expect(${locator(step)}).toHaveCount(${Number(step.expected ?? 0)});`);
      break;
    case 'assert_attribute':
      out.push(
        `await expect(${locator(step)}).toHaveAttribute(${json(
          step.attribute ?? '',
        )}, ${json(step.expected ?? '')});`,
      );
      break;
    case 'screenshot': {
      // P2-S2.5: prefix path with step index so basenames are unique and
      // ExecutionService.pickScreenshotByBasename can correlate each
      // screenshot to the test step that produced it. Two clashing
      // {target: "after.png"} steps used to overwrite each other; with
      // the prefix they become "step-03-after.png" / "step-07-after.png".
      const idxLabel = ctx
        ? `${ctx.kind}-${String(ctx.stepIndex).padStart(2, '0')}`
        : 'step';
      const userPart =
        step.target ?? `${slug(step.description ?? 'shot')}.png`;
      const finalName = ctx
        ? `${idxLabel}-${userPart.replace(/^[/.]+/, '')}`
        : userPart;
      out.push(
        `await page.screenshot({ path: ${json(finalName)}, fullPage: true });`,
      );
      break;
    }
    case 'scroll_into_view':
      out.push(`await ${locator(step)}.scrollIntoViewIfNeeded();`);
      break;
    default:
      out.push(`// UNSUPPORTED ACTION: ${step.action}`);
      break;
  }
  return out;
}

function locator(step: PlaywrightStep): string {
  const strat = step.selectorStrategy ?? 'testid';
  switch (strat) {
    case 'testid':
      return `page.getByTestId(${json(step.selector ?? '')})`;
    case 'role': {
      const opts: string[] = [];
      if (step.name) opts.push(`name: ${json(step.name)}`);
      if (step.selector) opts.push(`/* selector ignored for role */`);
      const optStr = opts.length ? `, { ${opts.join(', ')} }` : '';
      return `page.getByRole(${json(step.role ?? 'button')}${optStr})`;
    }
    case 'label':
      return `page.getByLabel(${json(step.selector ?? '')})`;
    case 'text':
      return `page.getByText(${json(step.selector ?? '')})`;
    case 'css':
      return `page.locator(${json(step.selector ?? '')})`;
    case 'xpath':
      return `page.locator(${json(`xpath=${step.selector ?? ''}`)})`;
    default:
      return `page.locator(${json(step.selector ?? '')})`;
  }
}

function timeoutOpt(step: PlaywrightStep): string {
  return step.timeout ? `, { timeout: ${step.timeout} }` : '';
}

function timeoutOptObj(step: PlaywrightStep): string {
  return step.timeout ? `{ timeout: ${step.timeout} }` : '';
}

function json(v: unknown): string {
  return JSON.stringify(v);
}

function escapeComment(s: string): string {
  return s.replace(/\*\//g, '* /').replace(/[\r\n]+/g, ' ');
}

function slug(s: string): string {
  return s.toLowerCase().replace(/[^a-z0-9]+/g, '-').replace(/^-|-$/g, '').slice(0, 40) || 'step';
}
