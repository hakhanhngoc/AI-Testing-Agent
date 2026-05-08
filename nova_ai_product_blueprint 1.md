## PHÂN TÍCH CHI TIẾT & PRODUCT BLUEPRINT

---

## I. TỔNG HỢP & PHÂN TÍCH YÊU CẦU

### 1.1. Bối cảnh dự án

| Hạng mục | Chi tiết |
|---|---|
| **Dự án** | NOVA AI-Powered Test Building a Flow PoC |
| **Khách hàng** | SK AX (SKT NOVA) — NOVA개발3팀 |
| **Mô hình** | T&M (Time & Material) |
| **Thời gian** | 2 tháng (01/05 – 30/06/2026) |
| **Tech Stack** | Java, Spring Boot, React, Playwright, Prompt Engineering, REST API |
| **Ngôn ngữ giao tiếp** | Korean |

### 1.2. Phân rã bài toán (Problem Decomposition)

Từ SOW + short REQs, bài toán gồm **2 trụ cột chính**:

```
┌─────────────────────────────────────────────────────────────┐
│                    BÀI TOÁN TỔNG THỂ                        │
│   "AI Agent-based Test Automation Platform (PoC)"           │
├──────────────────────────┬──────────────────────────────────┤
│   TRỤ CỘT 1: AI AGENTS  │  TRỤ CỘT 2: MANAGEMENT FRONT   │
│                          │                                  │
│  A1. Source Code Analyzer│  F1. Quản lý kịch bản kiểm thử  │
│  A2. Test Scenario/Case  │  F2. Quản lý Test Case           │
│      Generation Agent    │  F3. Quản lý Playwright          │
│  A3. Playwright JSON     │  F4. Review kết quả kiểm thử    │
│      Generation Agent    │                                  │
│  A4. Code Fix Suggestion │                                  │
│      Agent               │                                  │
└──────────────────────────┴──────────────────────────────────┘
```

### 1.3. Core Flow (chuỗi giá trị chính)

```
Source Code + Outputs (specs/design docs)
        │
        ▼
┌──────────────────────┐
│ A1. Code Analyzer    │ Parse code structure, extract components,
│                      │ API endpoints, business logic
└──────┬───────────────┘
       ▼
┌──────────────────────┐
│ A2. Test Scenario/   │ Auto-generate scenarios: happy path,
│     Case Generator   │ edge cases, boundary, exceptions
└──────┬───────────────┘
       ▼
┌──────────────────────┐
│ A3. Playwright JSON  │ Transform test cases → executable
│     Generator        │ Playwright JSON/script
└──────┬───────────────┘
       ▼
┌──────────────────────┐
│ Playwright Runner    │ Execute tests, capture results,
│                      │ screenshots, traces
└──────┬───────────────┘
       ▼
┌──────────────────────┐
│ F4. Result Review    │ Dashboard: Pass/Fail/Skip,
│     Dashboard        │ reviewer assign, approve
└──────┬───────────────┘
       ▼ (if FAIL)
┌──────────────────────┐
│ A4. Code Fix         │ Analyze failure + source code →
│     Suggestion Agent │ suggest code changes (diff)
└──────────────────────┘
```

**Key Insight:** SOW xác nhận Success Metric = *"Validate a continuous flow of auto-generate → run → result review → improvement suggestions"*. Nghĩa là **toàn bộ pipeline phải chạy E2E liên tục**, không phải từng module rời rạc.

---

## II. SOLUTION ARCHITECTURE

### 2.1. High-Level Architecture

```
┌─────────────────────────────────────────────────────────────────┐
│                    FRONTEND — React                             │
│  ┌──────────────┐┌──────────────┐┌────────────┐┌─────────────┐ │
│  │  Scenario    ││  Test Case   ││ Playwright  ││  Result     │ │
│  │  Management  ││  Management  ││ Management  ││  Review     │ │
│  │  (F1)        ││  (F2)        ││ (F3)        ││  (F4)       │ │
│  └──────┬───────┘└──────┬───────┘└──────┬──────┘└──────┬──────┘ │
└─────────┼───────────────┼───────────────┼──────────────┼────────┘
          │               │               │              │
          ▼               ▼               ▼              ▼
┌─────────────────────────────────────────────────────────────────┐
│                BACKEND — Java / Spring Boot                     │
│  ┌─────────────────────────────────────────────────────────┐    │
│  │                    REST API Layer                        │    │
│  │  /api/scenarios  /api/testcases  /api/playwright  /api/ │    │
│  │                                                  results│    │
│  └─────────────────────────────────────────────────────────┘    │
│  ┌──────────┐ ┌──────────┐ ┌──────────┐ ┌──────────────────┐   │
│  │ Scenario │ │ TestCase │ │Playwright│ │ Result / Review  │   │
│  │ Service  │ │ Service  │ │ Service  │ │ Service          │   │
│  └────┬─────┘ └────┬─────┘ └────┬─────┘ └────┬─────────────┘   │
│       └─────────────┴───────────┴─────────────┘                 │
│                          │                                      │
│  ┌───────────────────────┴──────────────────────────────────┐   │
│  │              Agent Orchestration Layer                    │   │
│  │  Workflow: Analyze → Generate → Execute → Review → Fix   │   │
│  └──────────────────────────────────────────────────────────┘   │
└─────────────────────────────┬───────────────────────────────────┘
                              │
┌─────────────────────────────┴───────────────────────────────────┐
│                    AI AGENT LAYER                                │
│  ┌────────────────┐ ┌────────────────┐ ┌──────────────────────┐ │
│  │ A2. Test       │ │ A3. Playwright │ │ A4. Code Fix         │ │
│  │ Scenario/Case  │ │ JSON Generator │ │ Suggestion Agent     │ │
│  │ Generator      │ │                │ │                      │ │
│  └───────┬────────┘ └───────┬────────┘ └──────────┬───────────┘ │
│          └──────────────────┴─────────────────────┘             │
│                         │                                       │
│  ┌──────────────────────┴───────────────────────────────────┐   │
│  │              LLM Integration (GPT-4 / Claude)            │   │
│  │              + Prompt Templates + Context Management      │   │
│  └──────────────────────────────────────────────────────────┘   │
└─────────────────────────────────────────────────────────────────┘
                              │
┌─────────────────────────────┴───────────────────────────────────┐
│                    INFRASTRUCTURE                                │
│  ┌──────────┐  ┌──────────┐  ┌──────────┐  ┌────────────────┐  │
│  │PostgreSQL│  │  Redis   │  │Playwright │  │ Git Service    │  │
│  │ (data)   │  │ (cache/  │  │ Runner    │  │ (source code   │  │
│  │          │  │  queue)  │  │ (Node.js) │  │  access)       │  │
│  └──────────┘  └──────────┘  └──────────┘  └────────────────┘  │
└─────────────────────────────────────────────────────────────────┘
```

### 2.2. Tech Stack Decision (Aligned with SOW)

| Layer | Technology | Lý do chọn |
|---|---|---|
| **Frontend** | React + Ant Design Pro | SOW chỉ định React; Ant Design Pro có sẵn layout quản trị |
| **Backend** | Java 17 + Spring Boot 3 | SOW chỉ định Java, Spring Boot |
| **AI Agent** | LangChain4j (Java) hoặc Python microservice | Tích hợp LLM, cần confirm với SK |
| **LLM** | GPT-4o / Claude (TBD) | Cần confirm với khách |
| **Test Runner** | Playwright (Node.js) | SOW chỉ định |
| **Database** | PostgreSQL | JSON support tốt cho test results |
| **Message Queue** | Redis (Spring Data Redis) | Async job: test execution |
| **Git Integration** | JGit / Git REST API | Đọc source code |

---

## III. PRODUCT BLUEPRINT

### 3.0. PoC Scope Prioritization Alignment

**Goal:** Keep the product blueprint aligned with the latest WBS so the 2-month delivery plan remains focused on a releasable PoC.

| Tier | Definition | Delivery Rule |
|---|---|---|
| **MUST-HAVE** | Minimum scope required to demonstrate the end-to-end PoC flow: source analysis -> scenario generation -> test case generation -> Playwright execution -> result review -> AI fix suggestion. | Must be committed in the baseline release scope. |
| **SHOULD-HAVE** | Improves quality, usability, or review efficiency, but the PoC can still be released without it. | Pull only after all MUST-HAVE scope is stable. |
| **NICE-TO-HAVE** | Governance, advanced review, bulk operations, analytics, or UI polish. | Defer unless confirmed spare capacity remains. |

| Epic | Total US | MUST-HAVE | SHOULD-HAVE | NICE-TO-HAVE |
|---|---|---|---|---|
| EPIC 1: Test Scenario Lifecycle Management | 8 | 4 | 1 | 3 |
| EPIC 2: Test Case Lifecycle Management | 9 | 3 | 1 | 5 |
| EPIC 3: AI-Powered Test Generation Pipeline | 6 | 3 | 2 | 1 |
| EPIC 4: Playwright Test Automation & Execution | 12 | 8 | 1 | 3 |
| EPIC 5: Test Result Review & Quality Assurance | 8 | 3 | 0 | 5 |
| EPIC 6: AI-Powered Code Fix Suggestions | 8 | 3 | 1 | 4 |
| EPIC 7: Platform Configuration | 6 | 5 | 0 | 1 |
| EPIC 8: Web Administration | 4 | 0 | 0 | 4 |
| **TOTAL** | **61** | **29** | **6** | **26** |

### 3.1. Module F1 — Quản lý Kịch bản Kiểm thử (Test Scenario Management)

**Mục đích:** Quản lý vòng đời test scenarios được AI sinh ra hoặc tạo thủ công.

| Feature | Description | Priority Tier | WBS Alignment |
|---|---|---|---|
| F1.1 Scenario List & Filters | View and locate generated scenarios by module, status, and source. | MUST-HAVE | US-1.1 |
| F1.2 AI Scenario Generation | Trigger Agent A2 from source code path and optional specification documents. | MUST-HAVE | US-1.5 |
| F1.3 Scenario Review & Edit | Open scenario detail, inspect source reference, and refine generated content before downstream use. | MUST-HAVE | US-1.3, US-1.6 |
| F1.4 Status Workflow | Move scenarios through Draft -> In Review -> Approved -> Archived. | SHOULD-HAVE | US-1.7 |
| F1.5 Manual Scenario Authoring | Create scenarios manually for uncovered or business-specific cases. | NICE-TO-HAVE | US-1.2 |
| F1.6 Scenario Cleanup | Delete obsolete scenarios to keep the workspace clean. | NICE-TO-HAVE | US-1.4 |
| F1.7 Versioning & Deduplication | Preserve history on regeneration and prevent silent overwrite of reviewed content. | NICE-TO-HAVE | US-1.8 |

**Data Model:**

```
TestScenario {
  id: UUID
  title: String
  description: Text
  module: String                    // target module/component
  type: Enum [HAPPY_PATH, EDGE_CASE, NEGATIVE, BOUNDARY]
  priority: Enum [HIGH, MEDIUM, LOW]
  status: Enum [DRAFT, IN_REVIEW, APPROVED, ARCHIVED]
  sourceCodeRef: String             // file path or component ref
  generatedBy: Enum [AI, MANUAL]
  version: Integer
  createdAt, updatedAt: Timestamp
}
```

---

### 3.2. Module F2 — Quản lý Test Case (Test Case Management)

**Mục đích:** Chi tiết hóa scenarios thành executable test cases.

| Feature | Description | Priority Tier | WBS Alignment |
|---|---|---|---|
| F2.1 Test Case List & Filters | View and manage generated test cases by scenario, status, and priority. | MUST-HAVE | US-2.1 |
| F2.2 AI Test Case Generation | Use Agent A2 to generate detailed steps, inputs, and expected results from scenarios. | MUST-HAVE | US-2.2 |
| F2.3 Test Case Review & Edit | Refine generated test cases before execution. | MUST-HAVE | US-2.4 |
| F2.4 Inline Step Editor | Edit, reorder, and maintain step-by-step test content in place. | SHOULD-HAVE | US-2.5 |
| F2.5 Manual Test Case Authoring | Create manual test cases when AI output is insufficient or domain knowledge is needed. | NICE-TO-HAVE | US-2.3 |
| F2.6 Coverage Mapping | Link test cases to requirements or feature identifiers. | NICE-TO-HAVE | US-2.7 |
| F2.7 Bulk Operations | Bulk approve, archive, or regenerate multiple test cases. | NICE-TO-HAVE | US-2.8, US-2.9 |
| F2.8 Test Case Cleanup | Delete obsolete or duplicate test cases. | NICE-TO-HAVE | US-2.6 |

**Data Model:**

```
TestCase {
  id: UUID
  scenarioId: FK → TestScenario
  title: String
  precondition: Text
  priority: Enum [CRITICAL, HIGH, MEDIUM, LOW]
  status: Enum [DRAFT, READY, EXECUTED, PASSED, FAILED]
  generatedBy: Enum [AI, MANUAL]
  version: Integer
  createdAt, updatedAt: Timestamp
}

TestStep {
  id: UUID
  testCaseId: FK → TestCase
  stepOrder: Integer
  action: Text
  inputData: Text
  expectedResult: Text
}
```

---

### 3.3. Module F3 — Quản lý Playwright (Playwright Management)

**Mục đích:** Sinh, quản lý, và chạy Playwright test files.

| Feature | Description | Priority Tier | WBS Alignment |
|---|---|---|---|
| F3.1 AI Playwright Generation | Use Agent A3 to transform approved test cases into Playwright JSON payloads. | MUST-HAVE | US-4.1 |
| F3.2 JSON Viewer & Editor | Inspect and refine generated Playwright JSON before dispatch. | MUST-HAVE | US-4.2, US-4.3 |
| F3.3 Single Test Dispatch | Execute one Playwright payload and track its status. | MUST-HAVE | US-4.4 |
| F3.4 Full Pipeline Run | Launch the full A1 -> A2 -> A2 -> A3 -> execution pipeline from one action. | MUST-HAVE | US-4.12 |
| F3.5 Environment & Runner Configuration | Configure base URL, browser, viewport, timeouts, and runner output settings. | MUST-HAVE | US-4.10, US-7.6 |
| F3.6 JSON-to-Script Conversion | Convert the custom Playwright JSON format into executable Playwright script. | MUST-HAVE | US-4.11 |
| F3.7 Execution Screenshots | Preserve screenshots for execution evidence and failure review. | MUST-HAVE | US-4.7 |
| F3.8 Near Real-Time Execution Log | Show execution progress through polling or streaming while a run is active. | SHOULD-HAVE | US-4.6 |
| F3.9 Batch Execution | Run multiple Playwright payloads in one action. | NICE-TO-HAVE | US-4.5 |
| F3.10 Execution History & Trace | Provide historical run visibility and deeper diagnostic trace access. | NICE-TO-HAVE | US-4.8, US-4.9 |

**Data Model:**

```
PlaywrightTest {
  id: UUID
  testCaseId: FK → TestCase
  jsonContent: JSONB              // Playwright test structure
  scriptContent: Text             // optional generated .spec.ts
  status: Enum [GENERATED, VALIDATED, EXECUTABLE]
  version: Integer
  createdAt, updatedAt: Timestamp
}

TestExecution {
  id: UUID
  playwrightTestId: FK → PlaywrightTest
  status: Enum [QUEUED, RUNNING, PASSED, FAILED, ERROR]
  startedAt, completedAt: Timestamp
  duration: Long                  // ms
  browserType: String
  logs: Text
  screenshotUrls: String[]
  traceUrl: String
}
```

**Playwright JSON Format (đề xuất):**

```json
{
  "testSuite": "Login Module Tests",
  "baseUrl": "https://target-app.example.com",
  "tests": [
    {
      "name": "TC001 - Valid Login",
      "steps": [
        { "action": "goto", "target": "/login" },
        { "action": "fill", "selector": "#username", "value": "admin@test.com" },
        { "action": "fill", "selector": "#password", "value": "password123" },
        { "action": "click", "selector": "button[type=submit]" },
        { "action": "assert_url", "expected": "/dashboard" },
        { "action": "assert_visible", "selector": ".welcome-message" }
      ]
    }
  ]
}
```

---

### 3.4. Module F4 — Review Kết quả Kiểm thử (Test Result Review)

**Mục đích:** Dashboard tổng hợp, review & approve kết quả, trigger code fix.

| Feature | Description | Priority Tier | WBS Alignment |
|---|---|---|---|
| F4.1 Result Dashboard & Recent Failures | Provide the PoC summary view and surface the latest failed runs. | MUST-HAVE | US-5.1, US-5.2 |
| F4.2 Failure Detail Drilldown | Inspect failed step, error message, screenshot, and execution log. | MUST-HAVE | US-5.3 |
| F4.3 Auto-Triggered AI Fix Suggestion | Trigger Agent A4 automatically after failed execution results. | MUST-HAVE | US-6.1 |
| F4.4 Diff Viewer & Fix Explanation | Show the suggested code change and explain why it is recommended. | MUST-HAVE | US-6.2, US-6.3 |
| F4.5 Copy Suggested Code | Allow developers to copy the suggested code block directly into the IDE. | SHOULD-HAVE | US-6.5 |
| F4.6 Review Workflow | Assign reviewer, comment, and approve or reject a reviewed result. | NICE-TO-HAVE | US-5.4, US-5.5, US-5.6 |
| F4.7 Comparison & Reporting | Compare run results and export reports for stakeholder review. | NICE-TO-HAVE | US-5.7, US-5.8 |
| F4.8 Patch Download & Suggestion Tracking | Support patch download and track accept/reject history for AI fix suggestions. | NICE-TO-HAVE | US-6.4, US-6.6, US-6.7, US-6.8 |

**Data Model:**

```
TestResult {
  id: UUID
  executionId: FK → TestExecution
  testCaseId: FK → TestCase
  status: Enum [PASSED, FAILED, SKIPPED, ERROR]
  errorMessage: Text
  screenshotUrl: String
  reviewStatus: Enum [PENDING, REVIEWED, APPROVED]
  reviewerId: FK → User
  reviewComment: Text
  createdAt: Timestamp
}

CodeFixSuggestion {
  id: UUID
  testResultId: FK → TestResult
  sourceFilePath: String
  originalCode: Text
  suggestedCode: Text
  explanation: Text
  status: Enum [SUGGESTED, ACCEPTED, REJECTED]
  createdAt: Timestamp
}
```

---

### 3.5. AI Agent Detail Design

#### Agent A2 — Test Scenario/Case Generation

```
INPUT:
  - Source code files (Java/Spring Boot controllers, services, React components)
  - Functional specs / design docs (optional)

PROCESSING:
  1. Parse source → extract: endpoints, methods, parameters, validations
  2. Build context: business logic map, dependency graph
  3. LLM prompt: "Given this code structure, generate test scenarios covering
     happy path, edge cases, boundary conditions, exception handling"
  4. Structure output into TestScenario + TestCase + TestStep objects

OUTPUT:
  - List<TestScenario> with nested List<TestCase> with nested List<TestStep>

PROMPT STRATEGY:
  - Code-aware: inject actual code snippets into context
  - Few-shot: include 2-3 example scenario/case pairs
  - Structured output: force JSON response format
```

#### Agent A3 — Playwright JSON Generation

```
INPUT:
  - TestCase with TestSteps
  - Target application URL + page structure hints

PROCESSING:
  1. Map abstract test steps → Playwright actions (goto, fill, click, assert)
  2. Resolve selectors: use data-testid, aria-label, CSS selectors
  3. Generate executable JSON structure
  4. Validate: check selector patterns, action completeness

OUTPUT:
  - PlaywrightTest.jsonContent (executable JSON)
  - Optional: generated .spec.ts file

EXECUTION:
  - JSON → Playwright Test Runner (Node.js service) → parse JSON → execute
```

#### Agent A4 — Code Fix Suggestion

```
INPUT:
  - TestResult (FAILED) + error details
  - Related source code file(s)
  - Original test case expectation

PROCESSING:
  1. Analyze failure: assertion error vs runtime error vs timeout
  2. Map failure to source code location
  3. LLM: "Given this test failure and source code, suggest minimal fix"
  4. Generate diff-style suggestion

OUTPUT:
  - CodeFixSuggestion with original vs suggested code + explanation
```

---

## IV. API ENDPOINTS (High-Level)

### Scenarios
| Method | Endpoint | Mô tả |
|---|---|---|
| GET | `/api/scenarios` | List scenarios (filter, paginate) |
| POST | `/api/scenarios` | Create scenario |
| POST | `/api/scenarios/generate` | AI generate scenarios from source |
| PUT | `/api/scenarios/{id}` | Update scenario |
| PATCH | `/api/scenarios/{id}/status` | Change status |

### Test Cases
| Method | Endpoint | Mô tả |
|---|---|---|
| GET | `/api/testcases` | List test cases |
| POST | `/api/testcases/generate` | AI generate from scenario |
| PUT | `/api/testcases/{id}` | Update test case |

### Playwright
| Method | Endpoint | Mô tả |
|---|---|---|
| POST | `/api/playwright/generate` | AI generate JSON from test case |
| POST | `/api/playwright/{id}/execute` | Trigger test execution |
| GET | `/api/playwright/{id}/result` | Get execution result |

### Results & Review
| Method | Endpoint | Mô tả |
|---|---|---|
| GET | `/api/results` | List results (dashboard data) |
| POST | `/api/results/{id}/fix-suggestion` | AI generate code fix |
| PATCH | `/api/results/{id}/review` | Submit review |

---

## V. SCREEN MAP (Wireframe Guide)

```
┌─ App Layout ─────────────────────────────────────────┐
│ ┌─ Sidebar ─┐  ┌─ Content ───────────────────────┐   │
│ │           │  │                                  │   │
│ │ Dashboard │  │  Tùy theo menu:                  │   │
│ │ Scenarios │  │                                  │   │
│ │ TestCases │  │  1. Dashboard (F4.1)             │   │
│ │ Playwright│  │     - Summary cards              │   │
│ │ Results   │  │     - Trend chart                │   │
│ │ Settings  │  │     - Recent failures            │   │
│ │           │  │                                  │   │
│ │           │  │  2. Scenario List (F1.1)         │   │
│ │           │  │     - Table + filters            │   │
│ │           │  │     - [Generate] button → modal  │   │
│ │           │  │     - Click row → detail/edit    │   │
│ │           │  │                                  │   │
│ │           │  │  3. Test Case Detail (F2.4)      │   │
│ │           │  │     - Info panel                 │   │
│ │           │  │     - Steps table (editable)     │   │
│ │           │  │     - [Generate Playwright] btn  │   │
│ │           │  │                                  │   │
│ │           │  │  4. Playwright Viewer (F3.2)     │   │
│ │           │  │     - JSON editor (Monaco)       │   │
│ │           │  │     - [Execute] button           │   │
│ │           │  │     - Execution log panel        │   │
│ │           │  │                                  │   │
│ │           │  │  5. Result Review (F4.2-F4.3)    │   │
│ │           │  │     - Failure detail             │   │
│ │           │  │     - Screenshot viewer          │   │
│ │           │  │     - Code fix diff view         │   │
│ │           │  │     - Review actions             │   │
│ └───────────┘  └──────────────────────────────────┘   │
└───────────────────────────────────────────────────────┘
```

---

## VI. MILESTONE → FEATURE MAPPING

| Sprint | Duration | Features | Deliverables |
|---|---|---|---|
| **Sprint 1** | 05/01 ~ 05/14 | MUST-HAVE platform foundation: authentication, navigation, Git/LLM/runner configuration, scenario list, test case list | Working platform shell, core configuration, initial browsing flows |
| **Sprint 2** | 05/15 ~ 05/31 | MUST-HAVE generation foundation: Agent A1, happy-path scenario generation, schema validation, scenario review/edit, test case generation, test case review/edit | Stable scenario and test case generation flow |
| **Sprint 3** | 06/01 ~ 06/15 | MUST-HAVE execution foundation: Agent A3, Playwright JSON viewer/editor, JSON-to-script conversion, single test dispatch, environment setup, screenshots | Auto-generate to execute flow available |
| **Sprint 4** | 06/16 ~ 06/30 | MUST-HAVE release scope: full pipeline run, results dashboard, recent failures, failure detail, Agent A4 auto-trigger, diff view, fix explanation, E2E validation and UAT | End-to-end PoC demo and releasable baseline |

> **Capacity rule:** Only pull SHOULD-HAVE stories after the MUST-HAVE pipeline is stable. NICE-TO-HAVE scope remains out of the baseline commitment.

---

## VII. RISK ANALYSIS (Bổ sung từ SOW)

| ID | Risk | Impact | Mitigation (cụ thể hóa) |
|---|---|---|---|
| R1 | Input quality thấp (source code/spec) | Agent sinh kết quả kém | Yêu cầu SK cung cấp sample repo + spec trước sprint 1; định nghĩa quality gate cho input |
| R2 | Playwright selector không ổn định | Test execution fail do UI changes | Ưu tiên `data-testid` attributes; fallback strategy (aria → css → xpath) |
| R3 | LLM output không nhất quán | Rework, test case chất lượng dao động | Temperature thấp, structured output (JSON mode), validation layer trước khi lưu DB |
| **R4 (mới)** | 2 tháng quá ngắn cho full scope | Không hoàn thành E2E flow | Freeze the baseline to MUST-HAVE only; pull SHOULD-HAVE selectively; defer NICE-TO-HAVE; daily standup and weekly scope review |
| **R5 (mới)** | Playwright JSON format chưa có standard | Mismatch giữa AI output và runner | Định nghĩa JSON schema từ sprint 1, dùng làm contract |

---

## VIII. NEXT STEPS

1. **Freeze the PoC baseline scope** using the MUST-HAVE stories in the latest WBS before development starts.
2. **Send the 8 clarification questions** to the SK PM to remove scope and environment ambiguity.
3. **Define the Playwright JSON Schema** as the primary contract between Agent A3 and the runner.
4. **Request sample source code and specification documents** so Agent A1 and Agent A2 can be validated early.
5. **Estimate MM (Man-Month)** against the MUST-HAVE baseline first, then add SHOULD-HAVE as optional capacity.
6. **Create detailed wireframes** for the highest-risk MUST-HAVE screens.
7. **Set up the project repository and boilerplate** (Spring Boot + React).

---