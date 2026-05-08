# nova-runner

Node.js 20 + Playwright 1.50 service. Consumes Playwright JSON (schema v0.1) via HTTP, converts to `.spec.ts`, executes, uploads artifacts to MinIO, publishes status to Redis pub/sub.

## Local dev

Prerequisites: Node 20+, npm.

```bash
npm install
npm run playwright:install    # downloads Chromium

# Run dev with auto-reload
npm run dev

# Build + run
npm run build && npm start

# Test
npm test
```

## Entry points

- `POST /execute` — receive `{ executionId, userActionId, mode, payload }` → validate → convert → run → return status
- `GET /health` — health check

## Key files (to be implemented Sprint 3)

- `src/converter.ts` — `convertJsonToSpec(payload)` → string `.spec.ts`
- `src/executor.ts` — spawn Playwright process, collect logs/screenshots/video
- `src/minio-uploader.ts` — put artifacts to `nova-artifacts` bucket
- `src/redis-publisher.ts` — pub/sub `runner:progress:{userActionId}`

## Playwright JSON contract

See `docs/playwright-json-schema-v0.1.json`. Any mismatch between input and schema → HTTP 400, `TestExecution.status = ERROR`, no Chromium launch.
