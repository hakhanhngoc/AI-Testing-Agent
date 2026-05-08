# NOVA AI Testing Agent — UAT 데모 스크립트 (Sprint 4)

> 대상: SK AX (SKT NOVA) — NOVA개발3팀 (한국어 진행, 영어 백업).
> 일자: 2026-06-30 코드 프리즈 직후 — 30분 데모 + 15분 Q&A.
> 환경: `docker compose -f infra/docker-compose.yml up -d` 가 활성 상태이며 backend/ai-agents/runner/frontend 가 모두 기동되어 있어야 합니다. 기본 자격 증명 `admin@nova.local / admin1234`.

데모는 4개 섹션으로 나뉘며 각 섹션은 화면 + 영어 키 메시지 + 한국어 요약을 포함합니다. 한국어 표현은 발표용 그대로 사용해도 됩니다.

---

## 0. 데모 사전 준비 (5분 전)

```bash
# 1. 인프라 띄우기
docker compose -f infra/docker-compose.yml up -d postgres redis minio minio-init

# 2. 백엔드
cd backend && ./mvnw spring-boot:run        # :8080

# 3. AI 에이전트 (mock 모드)
cd ai-agents && uv run uvicorn nova_agents.api:app --port 8000

# 4. 러너 (Playwright Chromium 미리 설치되어 있어야 함)
cd runner && npm run dev                    # :3100

# 5. 프론트엔드
cd frontend && npm run dev                  # :3000
```

체크리스트:
- [ ] `LLM_MOCK_MODE=true` (UAT는 모의 모드 — API 비용 없음)
- [ ] `POST http://localhost:8000/health` → `200 ok`
- [ ] `POST http://localhost:8080/actuator/health` → `200 UP`
- [ ] `POST http://localhost:3100/health` → `200 ok`
- [ ] 시드 시나리오 8개, 테스트 케이스 5개가 DB 에 보임 (ScenariosPage, TestCasesPage)

발표자는 스크린을 1280×800 으로 맞추고 브라우저는 첫 탭만 두세요.

---

## 1. 로그인 및 소스 업로드 (3 min)

**시나리오:** "QA 리드가 새로운 마이크로서비스 코드를 받아 NOVA 에 업로드합니다."

| 단계 | 화면 | 한국어 멘트 |
|------|------|--------------|
| 1.1 | `/login` | "관리자 계정으로 로그인합니다 — JWT 토큰은 30분 유효합니다." (`admin@nova.local / admin1234`) |
| 1.2 | `Header → Token Usage badge` | "오른쪽 상단의 토큰 사용량 배지는 60초마다 갱신되어 오늘 LLM 사용량을 실시간으로 보여줍니다." |
| 1.3 | `/settings → Source Code` | "PetClinic 소스 ZIP 을 업로드합니다 — 50MB 이하, 자동으로 zip-bomb / path-traversal 검사를 수행합니다." |
| 1.4 | 동일 화면 — 업로드 후 | "업로드된 ZIP은 MinIO 에 저장되고 BE 는 압축을 해제하지 않습니다. AI 에이전트가 필요할 때만 스트리밍으로 읽습니다." |

**핵심 메시지 (영어):** "Source uploads are streamed, never extracted server-side. Validation is zip-bomb and path-traversal safe."

---

## 2. AI 시나리오 + 테스트 케이스 생성 (5 min)

**시나리오:** "코드를 분석해 자동으로 시나리오와 테스트 케이스를 만들어 봅시다."

| 단계 | 화면 | 한국어 멘트 |
|------|------|--------------|
| 2.1 | `/scenarios` | "현재 화면에는 8개의 시드 시나리오가 보입니다. 새로운 시나리오를 생성해 보겠습니다." |
| 2.2 | `[AI Generate]` 버튼 | "이 버튼은 A1 (소스 분석) → A2 (시나리오 생성) 파이프라인을 실행합니다." |
| 2.3 | 모달 → `Start generation` | "Mock 모드라 실제 LLM 호출은 발생하지 않습니다. 그러나 token tracking 경로는 그대로 동작합니다." |
| 2.4 | 결과 모달 | "시나리오 N개 생성 — Module N개 / Endpoint N개. 모두 status=DRAFT, generatedBy=AI 로 기록됩니다." |
| 2.5 | 시나리오 상세 → `Submit for review` → `Approve` | "US-1.7 상태 머신: DRAFT → IN_REVIEW → APPROVED. 422 invalid_status_transition 응답이 잘못된 전이를 막습니다." |
| 2.6 | `[Generate test cases]` | "APPROVED 시나리오만 테스트 케이스를 생성할 수 있습니다 — flow image 14.01.33 의 게이트입니다." |
| 2.7 | `/testcases?scenarioId=...` | "그룹화된 테스트 케이스 목록 — Sort.by(scenario.id ASC, updatedAt DESC) 로 클러스터링됩니다." |

**핵심 메시지 (영어):** "Hard rule: only Approved scenarios can generate test cases. The 422 keeps your team's review process honest."

---

## 3. Playwright JSON 생성 → 디스패치 → 결과 (10 min)

**시나리오:** "선택한 테스트 케이스를 실제 실행 가능한 Playwright 코드로 만들어 실행합니다."

| 단계 | 화면 | 한국어 멘트 |
|------|------|--------------|
| 3.1 | `/testcases` 행 → `<>` 아이콘 | "각 테스트 케이스 행에 ⚡ Generate Playwright 액션이 있습니다." |
| 3.2 | 모달 → `baseUrl` 입력 (`http://localhost:8080`) | "타겟 앱의 base URL 만 입력하면 됩니다. 마지막 입력은 localStorage 에 저장됩니다." |
| 3.3 | `/playwright/:id` (자동 이동) | "Monaco 에디터에 v0.1 스키마 페이로드가 로드됩니다. 읽기 전용으로 시작하지만 [Edit JSON] 으로 편집 가능합니다." |
| 3.4 | `[Edit JSON]` → 한 글자 변경 → `Validate & Save` | "저장 시 백엔드 PlaywrightSchemaValidator 가 schemaVersion=0.1, baseUrl, tests[]·name·steps[]·action 을 검증합니다. 통과하면 status 가 GENERATED → VALIDATED 로 승격됩니다." |
| 3.5 | `[Dispatch to runner]` | "동기 디스패치: BE → Runner /execute → JSON→.spec.ts 변환 → Playwright 실행 → 아티팩트 업로드 → 결과 응답. PoC 단계라 동기로 동작합니다." |
| 3.6 | `/results/:id` (자동 이동) | "PASSED / FAILED 상태와 실행 시간이 표시됩니다. 스크린샷·trace·video 가 MinIO 에 저장되고 24시간 presigned URL 로 제공됩니다." |
| 3.7 | `Test results` 섹션 | "실패 시 에러 메시지와 스크린샷 썸네일이 인라인으로 표시됩니다." |
| 3.8 | `Logs` 섹션 | "Playwright stdout / stderr 가 60KB 까지 보존되어 fail 원인 파악에 사용됩니다." |

**핵심 메시지 (영어):** "The `playwright-json-schema-v0.1.json` is the locked contract between A3 and the runner. Any breaking change requires a version bump and migration of US-7.5/3.5/4.1/4.11."

---

## 4. AI 코드 수정 제안 (Sprint 4 핵심) (7 min)

**시나리오:** "테스트가 실패하면 NOVA 가 자동으로 코드 수정안을 제안합니다 — 단, 절대 자동 적용하지 않습니다."

| 단계 | 화면 | 한국어 멘트 |
|------|------|--------------|
| 4.1 | 결과가 `FAILED` 인 `/results/:id` | "테스트가 실패하면 페이지 하단에 AI Code Fix Suggestion 카드가 자동으로 표시됩니다." |
| 4.2 | `AI is analyzing failure and source code...` 스피너 | "페이지 로드 시 백엔드 GET /api/fixes/by-test-result/{id} 로 기존 제안 확인 후 없으면 POST /api/fixes/generate 로 A4 트리거. 자동 트리거는 FIX_SUGGESTION_AUTO 로 추적됩니다." |
| 4.3 | 카드 렌더링 후 | "왼쪽 = 원본 코드, 오른쪽 = AI 가 제안한 수정안. react-diff-viewer-continued 로 라인 단위 비교를 보여줍니다 (US-6.2)." |
| 4.4 | `Why this fix` 섹션 | "AI 가 왜 이 변경을 제안하는지 설명합니다 — 실패 원인 + 제안의 적절성 (US-6.3)." |
| 4.5 | `[Download patch]` | "통합 diff (.patch) 파일을 다운로드해 git apply 로 직접 적용합니다. **NOVA 는 절대로 자동 커밋하지 않습니다** — 클라이언트 결정에 따른 invariant 입니다." |
| 4.6 | `[Copy code]` | "스니펫만 복사할 수도 있습니다." |
| 4.7 | `[Mark applied]` 또는 `[Reject]` + 사유 | "수동 적용 후 마크하면 다음 페이지 로드 시 같은 제안이 다시 떠오르지 않습니다. 거부 시 사유를 기록합니다." |
| 4.8 | `[Retry analysis]` | "AI 가 잘못된 제안을 했다면 Retry 로 재분석 요청 — 새 제안은 FIX_SUGGESTION_RETRY 로 별도 추적됩니다 (US-6.1 AC4)." |

**핵심 메시지 (영어):** "Auto-commit is disabled by design. A4 suggests, the developer applies. Every suggestion is auditable in `code_fix_suggestions` with status SUGGESTED → ACCEPTED|REJECTED."

---

## 5. 토큰 사용량 추적 (3 min)

**시나리오:** "위에서 본 모든 LLM 호출이 어떻게 추적되는지 보여드립니다."

| 단계 | 화면 | 한국어 멘트 |
|------|------|--------------|
| 5.1 | Header 토큰 배지 클릭 → `/settings/usage` | "Total / Input / Output / Cost. 60초마다 갱신됩니다." |
| 5.2 | 24h / 7d / 30d 토글 | "기간별 KPI." |
| 5.3 | Action 테이블 → 행 펼치기 | "user_action → llm_audit 의 §9.3 계층 구조. 각 user action 안에 A1, A2_scenario, A2_testcase, A3, A4 LLM 호출이 모두 보입니다." |
| 5.4 | 컬럼 설명 | "provider · model · prompt version · input tokens · output tokens · cached hit · cost — 모두 mock 모드에서는 cost=$0 이지만 telemetry 경로는 유지됩니다." |

**핵심 메시지 (영어):** "Every single LLM call is captured: provider, model, prompt version, tokens, cost, cached hit. The hierarchy lets you debug a single user action down to individual provider calls."

---

## 6. Generate & Run Full Pipeline (1-Click 데모 — 5 min)

**시나리오:** "마지막으로 한 번의 클릭으로 전체 파이프라인을 실행해 보겠습니다."

| 단계 | 화면 | 한국어 멘트 |
|------|------|--------------|
| 6.1 | `/scenarios` → `[Generate & Run Full Pipeline]` | "한 번의 클릭으로 A1 → A2 시나리오 → 자동 승인 → A2 테스트 케이스 → A3 Playwright → 디스패치까지 실행합니다." |
| 6.2 | 모달 → `baseUrl` 입력 → `Run pipeline` | "demo flow 14.01.33 에 따라 첫 번째 시나리오는 자동 승인됩니다." |
| 6.3 | 결과 모달 — Statistic 카드 + Timeline | "scenarios=N · testcases=M · playwright=1 · execution=PASSED/FAILED · duration. Timeline 은 모든 단계 경계를 시간 순서로 보여줍니다." |
| 6.4 | `[Open execution]` → `/results/:id` | "실행 결과를 바로 확인할 수 있습니다." |
| 6.5 | `/settings/usage` | "한 번의 클릭으로 4개 user_action (SCENARIO_GENERATE, TESTCASE_GENERATE, PLAYWRIGHT_GENERATE, DISPATCH_TO_RUNNER) 이 stack 처럼 쌓이는 것을 확인할 수 있습니다." |

**핵심 메시지 (영어):** "End-to-end in one click — but every stage is observable, auditable, and recoverable."

---

## Q&A 단골 질문 대응

| 질문 | 한국어 답변 요지 |
|------|-------------------|
| Q1. 실제 LLM 비용은? | Mock 모드 = $0. 운영 모드 시 Gemini 2.5 Pro (A1, 2M context), Claude Sonnet 4.6 (A2/A3), Claude Haiku 4.5 (A4) 의 tiered 가격으로, 일일 사용자별 cap 은 `nova.llm.cost-cap-per-user-per-day-usd` 로 제한됩니다 (기본 $20). |
| Q2. 자동 커밋은 어떻게 하나요? | 하지 않습니다. A4 는 제안만 합니다. 개발자가 patch 다운로드 또는 코드 복사로 직접 적용합니다. 클라이언트 의사결정에 따른 invariant 입니다. |
| Q3. 로컬 외 환경 배포는? | docker-compose 5개 서비스 (postgres, redis, minio, backend, ai-agents, runner) — Sprint 5 에서 K8s helm chart 로 확장 예정. |
| Q4. JSON 스키마 변경 시? | `docs/playwright-json-schema-v0.1.json` 가 lock 됨. 변경 시 schemaVersion bump + US-7.5/3.5/4.1/4.11 migration 필요. |
| Q5. 시나리오/테스트 데이터 격리? | 모든 read-paths 가 user-scoped (실제로는 multi-tenant 가 아니라 단일 NOVA 팀이 사용). RLS 는 SOW 외 — Sprint 5 추가 검토. |
| Q6. AI 호출이 실패하면? | 502 ai_agents_unreachable / ai_agents_failed → FE 메시지로 노출. user_action.status=FAILED 로 기록되어 audit log 에 남습니다. A4 는 silent fail 후 Retry 버튼 제공. |
| Q7. 테스트 실행 동시성? | RunnerConfig.maxConcurrentRuns (기본 1) — Sprint 5 에서 Postgres SKIP LOCKED 큐로 확장. |

---

## 코드 프리즈 체크리스트 (2026-06-30 기준)

- [ ] `git status` 깨끗함, 모든 변경사항 commit
- [ ] `cd backend && ./mvnw verify` PASS
- [ ] `cd ai-agents && uv run pytest` PASS
- [ ] `cd frontend && npm run typecheck` PASS
- [ ] `cd frontend && npm run build` 성공
- [ ] `cd runner && npm run test` PASS (converter unit test 포함)
- [ ] `docker compose -f infra/docker-compose.yml up` 5분간 안정 — 컨테이너 모두 healthy
- [ ] 위 데모 시퀀스 1~6 을 실제로 한 번 처음부터 끝까지 시연 가능
- [ ] `LLM_MOCK_MODE=true` 가 `.env.example` 에 명시
- [ ] 코드 freeze 태그: `git tag -a v0.1.0-uat -m "Sprint 4 code freeze for SK NOVA UAT"`
- [ ] CLAUDE.md, NOVA_EXECUTION_PLAN.md, NOVA_WBS 1.md, blueprint 모두 최신 상태
- [ ] 알려진 미해결 이슈 / Known limitations 문서화 → 다음 섹션

## Sprint 4 알려진 한계 (Known limitations)

1. **A4 mock fixture 는 PetClinic 시나리오에 맞춰져 있음** — 다른 코드베이스에서는 단순한 fixture 가 표시됩니다. Sprint 5 에서 실제 LLM 연결 시 자동 해결.
2. **per-test results 는 top-level execution status 를 반영함** — Playwright JSON reporter parsing 은 Sprint 5 polish.
3. **dispatch 가 동기적임** — 큰 테스트 스위트 (>5분) 는 BE/Runner 모두 block. Sprint 5 에서 Redis pub/sub 으로 async 진행.
4. **Tree-sitter 기반 실제 A1** — 미구현. mock 모드에서 fixture CodeMap 사용. Sprint 5에서 진행 예정.
5. **LLM_MOCK_MODE=false 운영 미검증** — Anthropic / Vertex 키 발급 후 Sprint 5 첫 작업.
6. **/api/internal/llm-audit 인증** — 현재 Docker network isolation 만 의존. Sprint 4 hardening 으로 X-Internal-Secret 헤더 추가 예정 (코드 프리즈 후 patch).

---

> 이 스크립트는 발표 직전 한 번 더 dry-run 해 주세요. 환경 변수 ((`JWT_SECRET`, MinIO 자격증명) 가 .env 와 일치하지 않으면 5번 단계 실패할 수 있습니다.
