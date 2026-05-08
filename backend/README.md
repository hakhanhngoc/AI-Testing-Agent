# nova-backend

Java 17 + Spring Boot 3.3 + Spring AI. Primary REST API, auth, orchestration, token tracking aggregation.

## Local dev

Prerequisites: JDK 17, Maven 3.9+, running Postgres 16 + Redis 7 (use `infra/docker-compose.yml`).

```bash
# Run
./mvnw spring-boot:run

# Test
./mvnw test

# Build fat JAR
./mvnw package
```

## Entry points

- `http://localhost:8080/api/...` — REST API
- `http://localhost:8080/api/swagger-ui.html` — OpenAPI UI
- `http://localhost:8080/actuator/health` — health
- `http://localhost:8080/actuator/prometheus` — metrics

## Package layout

```
com.fpt.nova
├── auth           JWT login, user provisioning
├── scenario       F1 Scenario Management
├── testcase       F2 Test Case Management
├── playwright     F3 Playwright payload mgmt
├── result         F4 Result Review + A4 trigger
├── pipeline       Orchestration: A1→A2→A3→Runner→A4
├── source         ZIP upload, extraction, AST preprocess
├── usage          Token tracking, action audit (§9.3)
├── settings       LLM/Runner/Schema config
├── admin          EPIC 8 admin (NICE — Phase 2)
└── common         Shared infra (security, error, SSE, interceptors)
```

## Key subsystems (to be implemented Sprint 1+)

- `ActionTrackingInterceptor` — intercepts `/api/**/generate` and `/api/pipeline/run-full`, creates `user_actions` row, propagates `X-User-Action-ID` downstream.
- `AiAgentsClient` — WebClient to Python AI service; streams SSE progress.
- `RunnerClient` — WebClient to Node.js Playwright runner.
- `UsageAggregator` — `@Scheduled` rollup into `daily_usage_summary` materialized view.
