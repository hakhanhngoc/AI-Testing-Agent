/**
 * Smoke test for the JSON -> .spec.ts converter (US-4.11). The fixture is
 * a minimal valid v0.1 payload; assertions check the structural shape of
 * the emitted spec, not the exact whitespace.
 */
import { describe, it, expect } from 'vitest';
import { convertJsonToSpec, ConvertError } from '../src/converter.js';

const VALID_PAYLOAD = {
  schemaVersion: '0.1',
  testSuite: 'Owner Management',
  baseUrl: 'http://localhost:8080',
  tests: [
    {
      name: 'Create owner happy path',
      steps: [
        { action: 'goto', target: '/owners/new' },
        {
          action: 'fill',
          selectorStrategy: 'label',
          selector: 'First Name',
          value: 'George',
        },
        {
          action: 'click',
          selectorStrategy: 'role',
          role: 'button',
          name: 'Add Owner',
        },
        { action: 'wait_for_url', target: '/owners/*', timeout: 5000 },
        {
          action: 'assert_visible',
          selectorStrategy: 'text',
          selector: 'George Franklin',
        },
      ],
    },
  ],
};

describe('convertJsonToSpec', () => {
  it('emits a valid Playwright Test spec for a v0.1 payload', () => {
    const spec = convertJsonToSpec(VALID_PAYLOAD);
    expect(spec).toContain("import { test, expect } from '@playwright/test';");
    expect(spec).toContain('test.use({ baseURL: "http://localhost:8080" });');
    expect(spec).toContain("test.describe(\"Owner Management\"");
    expect(spec).toContain("test(\"Create owner happy path\"");
    expect(spec).toContain('await page.goto("/owners/new");');
    expect(spec).toContain('page.getByLabel("First Name")');
    expect(spec).toContain('page.getByRole("button", { name: "Add Owner" })');
    expect(spec).toContain('await page.waitForURL("/owners/*", { timeout: 5000 });');
    expect(spec).toContain('toBeVisible');
  });

  it('overrideBaseUrl wins over payload.baseUrl', () => {
    const spec = convertJsonToSpec(VALID_PAYLOAD, {
      overrideBaseUrl: 'https://staging.example.com',
    });
    expect(spec).toContain('test.use({ baseURL: "https://staging.example.com" });');
  });

  it('rejects payload missing required keys', () => {
    expect(() =>
      convertJsonToSpec({ schemaVersion: '0.1', tests: [] }),
    ).toThrow(ConvertError);
  });

  it('rejects unknown action', () => {
    expect(() =>
      convertJsonToSpec({
        ...VALID_PAYLOAD,
        tests: [
          {
            name: 'X',
            steps: [{ action: 'totallyMadeUp' as never, target: '/' }],
          },
        ],
      }),
    ).toThrow(ConvertError);
  });
});
