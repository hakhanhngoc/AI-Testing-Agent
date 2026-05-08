# NOVA Helm chart (P2-S5 starter)

Provisional Helm chart for the NOVA AI Testing Agent stack. This is a
**starter** — not a production-grade chart. Review with FPT senior
engineering and SK NOVA ops before promoting beyond a smoke-test
namespace.

## What's in scope

The chart deploys the four application services:

| Component | Image | Port |
|---|---|---|
| `backend`   | Spring Boot — `/api/**`              | 8080 |
| `ai-agents` | FastAPI — `/agents/**`, `/llm/**`    | 8000 |
| `runner`    | Node — `/dispatch`, `/health`        | 3100 |
| `frontend`  | Nginx serving Vite build             | 3000 |

Plus a single Ingress fronting both `/api` (backend) and `/` (frontend),
with the SSE-friendly nginx annotations needed for the
`/api/executions/{id}/events` stream.

## What's NOT in scope (intentionally)

- **Postgres**, **Redis**, **MinIO**: production deploys use dedicated
  operators (Crunchy/Bitnami/MinIO Operator), not Helm subcharts. Wire
  the connection details into the `nova-secrets` secret described below.
- **Grafana / Loki / Tempo**: separate observability stack. The chart
  exposes Prometheus-scrape annotations on the backend pod for whatever
  tooling lives in the cluster.
- **Postgres migrations**: the backend container runs Flyway on startup;
  for a managed DB, run migrations as a one-off Job before the rolling
  deploy (Helm post-install hook recipe documented in the runbook).

## Required secret: `nova-secrets`

The chart references a single Kubernetes secret named `nova-secrets`
(override via `values.yaml::secrets.existing`). Create it before
`helm install`:

```bash
kubectl create secret generic nova-secrets \
  --from-literal=jwt-secret="$(openssl rand -base64 64)" \
  --from-literal=internal-secret="$(openssl rand -base64 48)" \
  --from-literal=anthropic-api-key="sk-ant-..." \
  --from-literal=google-vertex-project-id="your-gcp-project" \
  --from-literal=seed-admin-password="long-strong-password" \
  --from-literal=postgres-url="jdbc:postgresql://postgres:5432/nova" \
  --from-literal=postgres-user="nova" \
  --from-literal=postgres-password="..." \
  --from-literal=redis-host="redis" \
  --from-literal=minio-endpoint="http://minio:9000" \
  --from-literal=minio-root-user="nova_minio" \
  --from-literal=minio-root-password="..."
```

Vertex SA JSON (for Gemini/A1) goes in a separate secret:

```bash
kubectl create secret generic nova-vertex-sa \
  --from-file=key.json=/path/to/vertex-sa.json
```

## Install

```bash
helm install nova infra/helm/nova \
  --namespace nova --create-namespace \
  --values infra/helm/nova/values.yaml
```

Override per environment with a sibling values file (e.g.
`values-prod.yaml`). The defaults in `values.yaml` are the smallest set
of reasonable production-leaning toggles (`AUTH_COOKIE_SECURE=true`,
`SPRING_PROFILES_ACTIVE=prod`, `LLM_MOCK_MODE=false`).

## Going-real verification

After install:

```bash
# 1. Backend reachable + Flyway ran
kubectl -n nova exec deploy/nova-backend -- curl -s localhost:8080/actuator/health

# 2. ai-agents got the internal secret + can call backend
kubectl -n nova exec deploy/nova-ai-agents -- curl -s localhost:8000/health

# 3. Cookie auth across the ingress (replace nova.example.com with your host)
curl -i -c /tmp/cookies.txt -H 'Content-Type: application/json' \
  -d '{"email":"admin@nova.local","password":"<seed admin password>"}' \
  https://nova.example.com/api/auth/login
# Expect: 200 + Set-Cookie: nova_access_token=...; Secure; HttpOnly

curl -s -b /tmp/cookies.txt https://nova.example.com/api/auth/me
# Expect: 200 with {id, email, displayName, role}
```

## Multi-tenant rollout (P2-S6.5 — required for SK AX prod)

SK AX confirmed Q3=yes on 2026-04-28: multi-tenancy is REQUIRED. The
implementation lives in V3 (column), V4 (policies), V6 (ENABLE RLS),
V7 (PLATFORM_ADMIN role + admin promote). The Helm `values.yaml`
default is now `NOVA_TENANCY_RLS_ENABLED: "true"` — production-leaning,
not deferred.

Sub-decisions in effect (see [docs/phase-2-plan.md](../../docs/phase-2-plan.md)):
- Q3.1=(c) **One tenant per user**. Tenants aren't a separate table —
  each user's `tenant_id` is a fresh UUID assigned by `AdminUserService`.
- Q3.2=(a) **Admin manual create** via `POST /api/admin/users`.
  No self-serve registration.
- Q3.3=(a) **`PLATFORM_ADMIN` role bypasses RLS** by setting
  `app.tenant_id=''`. The seeded `admin@nova.local` (DevSeedRunner)
  carries this role with `tenant_id='system'`.

### Going-real for tenant isolation

```bash
# 1. Apply migrations (V6 enables RLS; V7 adds PLATFORM_ADMIN role)
#    The backend container runs Flyway on startup, so this happens
#    automatically on rolling deploy. For a managed DB, run as a Job:
kubectl -n nova exec -it deploy/nova-backend -- \
  java -jar /app/app.jar -Dspring.flyway.enabled=true -Dspring.main.web-application-type=none

# 2. Confirm V6 + V7 ran cleanly
kubectl -n nova exec -it sts/postgres -- psql -U nova nova \
  -c "SELECT version FROM flyway_schema_history WHERE version IN ('6','7') ORDER BY version;"
kubectl -n nova exec -it sts/postgres -- psql -U nova nova \
  -c "SELECT relname, relrowsecurity FROM pg_class WHERE relname IN ('test_scenarios','llm_audit') ORDER BY relname;"
# Expect: relrowsecurity = t for both rows.

# 3. NOVA_TENANCY_RLS_ENABLED is already true in values.yaml. Verify
#    the running pod has the env:
kubectl -n nova exec deploy/nova-backend -- printenv NOVA_TENANCY_RLS_ENABLED
# Expect: true

# 4. Run the multi-tenant smoke (locally against the ingress)
BASE=https://nova.example.com bash .smoke/smoke_p2s65_multitenant.sh
# Expect: passed=10 failed=0 — 2 fresh users, distinct tenant UUIDs,
# each starts with 0 scenarios, PLATFORM_ADMIN sees all, non-admin
# blocked from /api/admin/users.

# 5. (Optional) Spot-check from psql that a tenant's session var
#    actually filters. Replace <uuid> with a real tenant_id from users.
kubectl -n nova exec -it sts/postgres -- psql -U nova nova <<'SQL'
BEGIN;
SET LOCAL app.tenant_id = '00000000-0000-0000-0000-000000000000';  -- bogus
SELECT COUNT(*) AS visible_scenarios FROM test_scenarios;
-- Expect: 0
ROLLBACK;
SQL
```

### Roll back RLS

If a critical regression surfaces, revert in this order — DO NOT skip
step 1, otherwise every request 0-rows because the session var is
unset against enabled RLS:

```bash
# 1. Disable RLS in the chart (filter stops setting app.tenant_id)
helm upgrade nova infra/helm/nova --reuse-values \
  --set backend.env.NOVA_TENANCY_RLS_ENABLED=false

# 2. Disable RLS at the table level (V6 reverse)
kubectl -n nova exec -it sts/postgres -- psql -U nova nova <<'SQL'
DO $$
DECLARE t TEXT;
DECLARE tables TEXT[] := ARRAY[
  'source_code_uploads','test_scenarios','test_cases','test_steps',
  'playwright_tests','test_executions','test_results','code_fix_suggestions',
  'pipeline_runs','pipeline_stage_logs','user_actions','llm_audit',
  'audit_logs','code_embeddings'];
BEGIN
  FOREACH t IN ARRAY tables LOOP
    EXECUTE format('ALTER TABLE %I DISABLE ROW LEVEL SECURITY', t);
    EXECUTE format('ALTER TABLE %I NO FORCE ROW LEVEL SECURITY', t);
  END LOOP;
END $$;
SQL
```

The policies themselves remain (cheap to leave defined). Re-enable by
flipping the env back to `true` and re-running V6 — it's idempotent.
