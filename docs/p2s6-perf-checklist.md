# P2-S6 Performance Checklist (A4 + A5)

> Offline-prepared checklist to run when staging has real-LLM traffic
> for ≥1 day. The point isn't to add speculative indexes — it's to
> measure first, then add only what `EXPLAIN ANALYZE` proves we need.
> Runtime decisions go in `V8__perf_indexes.sql` (deferred until staging
> data is available).

## Pre-requisites

Before running anything below:

1. **Staging has data.** Need ≥500 `test_executions`, ≥2k `llm_audit`,
   ≥10 distinct users (so RLS plans are realistic). Empty tables show
   sequential scans regardless — meaningless.
2. **Run the UAT suite (B1)** at least once with `LLM_MOCK_MODE=false`.
3. **Postgres logs slow queries.** Set per-deploy:
   ```sql
   ALTER SYSTEM SET log_min_duration_statement = '200ms';
   ALTER SYSTEM SET log_lock_waits = on;
   SELECT pg_reload_conf();
   ```
4. **Hibernate statistics on** (BE side, smoke profile only — production
   adds 1–2% overhead per query so leave OFF when not actively profiling):
   ```yaml
   spring:
     jpa:
       properties:
         hibernate.generate_statistics: true
         hibernate.session.events.log.LOG_QUERIES_SLOWER_THAN_MS: 200
   logging:
     level:
       org.hibernate.stat: DEBUG
       org.hibernate.engine.internal.StatisticalLoggingSessionEventListener: INFO
   ```
   Restart BE and re-run UAT. The stats logger prints aggregate counts
   per request once the session ends.

---

## A4 — Postgres index pass

The V1 baseline already has good coverage on the obvious join columns
and `created_at` filters. The gaps below are **candidates** — confirm
each via EXPLAIN before adding. The composite-with-tenant_id pattern is
the most likely real win post-P2-S6.5 (every read now has implicit
tenant predicate via RLS).

### A4.1 — KPI dashboard queries (US-5.1)

Source: [TestExecutionRepository.java](../backend/src/main/java/com/fpt/nova/execution/TestExecutionRepository.java)

```sql
-- countByStatusSince — already covered by idx_executions_status
EXPLAIN (ANALYZE, BUFFERS)
  SELECT COUNT(*) FROM test_executions
   WHERE status = 'PASSED' AND created_at >= NOW() - INTERVAL '7 days';
-- Expect: Index Only Scan using idx_executions_status, Heap Fetches ≈ 0
-- If Seq Scan → table size < ~10k rows, ignore.
-- If Index Scan + high Heap Fetches → run VACUUM ANALYZE test_executions

-- avgDurationSince — needs status IN (PASSED, FAILED) — same index serves
EXPLAIN (ANALYZE, BUFFERS)
  SELECT AVG(duration_ms) FROM test_executions
   WHERE status IN ('PASSED', 'FAILED') AND created_at >= NOW() - INTERVAL '7 days';

-- countAllSince — no status predicate
EXPLAIN (ANALYZE, BUFFERS)
  SELECT COUNT(*) FROM test_executions WHERE created_at >= NOW() - INTERVAL '7 days';
-- Watch for: Seq Scan when table > 100k rows. Composite (status, created_at)
-- DOES help here too (Postgres can index-skip-scan), but raw (created_at DESC)
-- would be cheaper. Add ONLY if Buffers > 5000 in real plan.
```

### A4.2 — Token tracking aggregations (§9.3)

Source: [UserActionRepository.java](../backend/src/main/java/com/fpt/nova/usage/UserActionRepository.java)

```sql
-- aggregateInRange — covered by idx_user_actions_user_started
EXPLAIN (ANALYZE, BUFFERS)
  SELECT COUNT(*), SUM(tokens_input), SUM(tokens_output), SUM(cost_usd)
    FROM user_actions
   WHERE user_id = '<some-uuid>'
     AND started_at >= NOW() - INTERVAL '1 day'
     AND started_at <  NOW();
-- Expect: Index Scan using idx_user_actions_user_started.
-- Post-RLS: planner will add tenant_id = current_setting(...) filter — should
-- still hit the index but check Heap Fetches.

-- breakdownByAction — same index but groups by action_type
EXPLAIN (ANALYZE, BUFFERS)
  SELECT action_type, COUNT(*), SUM(cost_usd)
    FROM user_actions
   WHERE user_id = '<some-uuid>'
     AND started_at >= NOW() - INTERVAL '7 days'
   GROUP BY action_type
   ORDER BY SUM(cost_usd) DESC;
-- If GroupAggregate is slow (>200ms): add idx_user_actions_user_type_started
-- ON user_actions(user_id, action_type, started_at DESC). Verify gain first.
```

### A4.3 — Grafana cost dashboard (P2-S5 + P2-S6.5)

Source: [nova-llm-cost.json](../infra/grafana/dashboards/nova-llm-cost.json)

```sql
-- "Cost today" stat panel
EXPLAIN (ANALYZE, BUFFERS)
  SELECT SUM(cost_usd) FROM llm_audit
   WHERE created_at >= date_trunc('day', NOW() AT TIME ZONE 'UTC');
-- Covered by idx_llm_audit_created.

-- "Top spenders today" — joins llm_audit → user_actions → users
EXPLAIN (ANALYZE, BUFFERS)
  SELECT u.email, u.tenant_id, COUNT(*), SUM(la.cost_usd)
    FROM llm_audit la
    JOIN user_actions ua ON ua.id = la.user_action_id
    JOIN users u ON u.id = ua.user_id
   WHERE la.created_at >= date_trunc('day', NOW() AT TIME ZONE 'UTC')
   GROUP BY u.email, u.tenant_id
   ORDER BY SUM(la.cost_usd) DESC LIMIT 25;
-- Watch the join order. PG's planner usually picks la-driven; if it picks
-- ua-driven (no created_at filter) we'd waste a Seq Scan. If so, add
-- idx_user_actions_id_user (covering) — but verify first.

-- Tenant breakdown (P2-S6.5 panel) — reads daily_usage_summary mat-view
EXPLAIN (ANALYZE, BUFFERS)
  SELECT day, tenant_id, total_cost_usd FROM daily_usage_summary
   WHERE day >= CURRENT_DATE - INTERVAL '14 days'
   ORDER BY day, tenant_id;
-- Mat-view should be indexed on (day, tenant_id) — V3 only added (day) and
-- (tenant_id) separately. If plan shows Sort node, add the composite.
```

### A4.4 — Recent failures (US-5.2)

```sql
-- findTop20ByStatusOrderByCreatedAtDesc — explicitly indexed
EXPLAIN (ANALYZE, BUFFERS)
  SELECT * FROM test_executions
   WHERE status = 'FAILED' ORDER BY created_at DESC LIMIT 20;
-- Expect Index Scan Backward using idx_executions_status.
```

### A4.5 — RLS overhead probe

```sql
-- Same query inside a tenant context vs PLATFORM_ADMIN bypass.
-- Run twice and diff "Total Time".
BEGIN;
SET LOCAL app.tenant_id = '<a-real-tenant-uuid>';
EXPLAIN (ANALYZE, BUFFERS)
  SELECT COUNT(*) FROM test_scenarios;   -- with policy filter
ROLLBACK;

BEGIN;
SET LOCAL app.tenant_id = '';   -- PLATFORM_ADMIN bypass
EXPLAIN (ANALYZE, BUFFERS)
  SELECT COUNT(*) FROM test_scenarios;
ROLLBACK;
```
Acceptable overhead: < 10% of base. If the policy adds > 100ms on a
hot path, add `(tenant_id, created_at DESC)` composite indexes per the
candidate list below.

### A4.6 — Candidate index migrations (V8 — write only what EXPLAIN justifies)

Each line is a **draft**. Verify the corresponding plan first:

```sql
-- Only if A4.1 countAllSince Buffers > 5000 on staging
CREATE INDEX CONCURRENTLY idx_executions_created
    ON test_executions(created_at DESC);

-- Only if A4.2 breakdownByAction GroupAggregate > 200ms
CREATE INDEX CONCURRENTLY idx_user_actions_user_type_started
    ON user_actions(user_id, action_type, started_at DESC);

-- Likely needed post-P2-S6.5 — RLS adds implicit tenant_id filter on every
-- read of these tables. Verify by comparing A4.5 plans.
CREATE INDEX CONCURRENTLY idx_scenarios_tenant_created
    ON test_scenarios(tenant_id, created_at DESC);
CREATE INDEX CONCURRENTLY idx_executions_tenant_created
    ON test_executions(tenant_id, created_at DESC);
CREATE INDEX CONCURRENTLY idx_llm_audit_tenant_created
    ON llm_audit(tenant_id, created_at DESC);
CREATE INDEX CONCURRENTLY idx_user_actions_tenant_started
    ON user_actions(tenant_id, started_at DESC);

-- Only if A4.3 daily_usage_summary plan shows Sort node:
CREATE INDEX CONCURRENTLY idx_daily_usage_day_tenant
    ON daily_usage_summary(day, tenant_id);
```

`CREATE INDEX CONCURRENTLY` because production cannot tolerate the
ACCESS EXCLUSIVE lock that the non-concurrent variant takes.

---

## A5 — JVM heap + N+1 cleanup

### A5.1 — Hibernate statistics scrape

After Hibernate stats are on (see Pre-requisites) and the UAT suite
runs once, look for these in the log:

```
StatisticalLoggingSessionEventListener: Session Metrics {
    <ms> nanoseconds spent acquiring N JDBC connections
    <ms> nanoseconds spent preparing N JDBC statements
    <ms> nanoseconds spent executing N JDBC statements
    <ms> nanoseconds spent executing N JDBC batches
    <ms> nanoseconds spent performing N L2C puts
    <ms> nanoseconds spent performing N L2C hits
    <ms> nanoseconds spent performing N L2C misses
}
```

**Red flags:**
- > 20 JDBC statements per HTTP request → likely N+1
- L2C misses ≫ hits in steady state → cache config wrong
- "spent executing batches" = 0 with high update count → batching disabled

### A5.2 — N+1 detection on the known list paths

The list paths already use `@EntityGraph` overrides (see [CLAUDE.md](../CLAUDE.md)
"List pages with related entities"). Audit each via the stats log:

| List endpoint | Repository method | Expected #SQL |
|---|---|---|
| GET /api/test-cases | `TestCaseRepository.findAll(Spec, Pageable)` | 2 (count + select-with-graph) |
| GET /api/scenarios | `TestScenarioRepository.findAll(Spec, Pageable)` | 2 |
| GET /api/executions | `TestExecutionRepository.findAll(Spec, Pageable)` | 2 |
| GET /api/playwright | `PlaywrightTestRepository.findAll(Spec, Pageable)` | 2 |
| GET /api/admin/users (P2-S6.5) | `UserRepository.findAll(Pageable)` | 2 — no joins, simple |
| GET /api/usage/me/actions | `UserActionRepository.findByUserIdOrderByStartedAtDesc` | 2 |
| GET /api/usage/me/actions/{id} | `LlmAuditRepository.findByUserActionIdOrderByCreatedAtAsc` | 1 |

If any endpoint shows > expected count, the @EntityGraph isn't applied
or a lazy field is being read in the controller/serializer. Common
culprit: a DTO factory method that calls `entity.getRelated().getName()`
on a lazy field outside the transaction.

### A5.3 — JVM heap baseline

Backend container's `livenessProbe initialDelaySeconds: 60` plus a
6-component Spring Boot startup means the heap warms over ~2 min.
After warm:

```bash
# Inside the backend pod
jcmd <pid> GC.heap_info
jcmd <pid> VM.native_memory summary    # only if -XX:NativeMemoryTracking=summary at start
jstat -gcutil <pid> 1000 60
```

**Targets** (single-replica baseline; bump for multi-replica):
- Heap after warm-up: < 50% of max
- Old gen growth between full GCs: < 100MB/min idle, < 500MB/min under UAT load
- Full GC frequency: ≤ 1/hr in steady state. > 1/min = leak suspect, profile first.

If sustained > 70% of max with no leak (just sized too small): bump
helm `backend.resources.requests/limits.memory` from 1Gi/2Gi → 2Gi/4Gi
and `JAVA_OPTS=-Xmx3g` (leaving 1Gi headroom).

### A5.4 — Spring Boot startup time (cold start)

```bash
kubectl -n nova logs deploy/nova-backend | grep "Started.*Application"
# "Started NovaBackendApplication in <N> seconds"
```

Targets: < 90s cold, < 60s warm. If > 120s, profile with
`-XX:+PrintApplicationStartupReport` and audit the `@PostConstruct`
chain — `LlmAuditEncryption.init()` is now in there (P2-S6 A2) but
should be a few ms.

### A5.5 — Suspect spots for N+1 (manual review)

These are the places I'd check first based on entity relationships:

- **`PipelineController.runFull`** loops scenarios → may lazy-load each
  scenario's testcases. Confirmed `@EntityGraph` is on the list path,
  but the inner loop uses point-reads — verify every lazy access is
  inside the same `@Transactional` boundary.
- **`ExecutionEventStreamController`** snapshot frame — called once per
  SSE connection. Renders `ExecutionDetail` which pulls
  `playwrightTest.testCase.scenario.title`. Lazy chain. Should already
  be `@EntityGraph` but the SSE controller is reactive, may not honor
  the same session.
- **`UsageQueryService.get(userId, actionId)`** — already uses
  `findByUserActionIdOrderByCreatedAtAsc` (single SELECT), then
  `LlmCallRow.from(audit, decrypted)` per row. The decrypt path is
  CPU-only (no DB). OK.

---

## V8 migration — write only what staging proves

Don't merge a speculative `V8__perf_indexes.sql`. Each `CREATE INDEX
CONCURRENTLY` line goes in only when the corresponding A4.* EXPLAIN
shows the gain on real data. Migration body is ready in §A4.6 — copy
the lines that pass the staging gate into a single V8 with one comment
block per index citing the EXPLAIN-before/after timings.

## Rollback

`DROP INDEX CONCURRENTLY` is online (no ACCESS EXCLUSIVE). If V8
introduces a regression on writes:

```sql
DROP INDEX CONCURRENTLY IF EXISTS idx_<name>;
```

Postgres will pick the next-best plan immediately.

---

## What this doc isn't

- Not a substitute for FPT senior eng review (P2-S6 C4) — that catches
  things EXPLAIN can't (concurrency hot-spots, cache invalidation logic).
- Not a "rerun on every release" checklist. It's a one-time pass for
  P2-S6 cutover. Subsequent releases lean on Grafana alerts (queue
  stuck > 5min, p95 > threshold) for early signal.
