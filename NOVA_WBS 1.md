# MASTER FEATURE LIST (AGILE BACKLOG)

> **Project:** NOVA AI-Powered Test Workflow PoC  
> **Version:** 1.1  
> **Date:** 2026-04-21  
> **Source:** nova_ai_product_blueprint.md

---

## BA EFFORT ESTIMATION

> **Scope:** Business Analyst effort required to complete all Requirement Documents within the first 5 weeks (May 1 – Jun 6, 2026), running in overlapping handoff batches ("gối đầu") so Dev/Test teams receive Epic-level REQ packages progressively.
>
> **AI-Assisted Productivity Assumption:** BA applies AI tools (GitHub Copilot, ChatGPT, prompt templates) for draft generation, AC structuring, meeting prep, and doc formatting. This yields an estimated **40% productivity gain** vs. traditional manual BA approach.
>
> **Capacity:** 1 BA × 40 hrs/week × 5 weeks = **200 hrs total**

### Estimation Rate Card (AI-Assisted)

| Complexity | Clarification (Study / Meeting) | Create Requirement Document | Notes |
|---|---|---|---|
| **Complex** | 3 hrs | 4 hrs | Multi-agent flows, real-time features, cross-cutting rules — AI drafts skeleton AC; BA refines with client |
| **Medium** | 2 hrs | 2.5 hrs | Standard CRUD + moderate logic — AI generates 70% of REQ doc; BA validates and tailors |
| **Simple** | 1 hr | 1.5 hrs | Basic CRUD / read-only — AI produces near-complete REQ; BA reviews and signs off |

> **Without AI baseline:** Complex = 5h / 7h · Medium = 3.5h / 4h · Simple = 1.5h / 2.5h → AI saves ~35–40% per story.
>
> **NICE-TO-HAVE stories:** BA creates a lightweight requirements **stub** only (title, actor, 2–3 bullet AC points). Full REQ doc elaboration is deferred to Phase 2. Stub effort (~0.5–1h each) is absorbed into the Clarification column only; the Create Requirement Document cell shows `stub`.

### Epic Delivery Schedule (Gối Đầu — Overlapping Handoff)

| Week | Dates | BA Focus Epics | Handoff to Dev/Test |
|---|---|---|---|
| Week 1 | May 1 – May 9 | EPIC 7 (all MUST-HAVEs) + EPIC 1 (MUST-HAVEs) | EPIC 7 REQ package → Dev begins platform/auth setup |
| Week 2 | May 11 – May 16 | EPIC 3 (MUST-HAVEs + SHOULD-HAVEs) + EPIC 2 (MUST-HAVEs) | EPIC 1 + EPIC 3 REQ packages → Dev begins AI agent implementation |
| Week 3 | May 19 – May 23 | EPIC 4 (MUST-HAVEs) + EPIC 5 (MUST-HAVEs) | EPIC 2 + EPIC 4 REQ packages → Dev begins test execution module |
| Week 4 | May 26 – May 30 | EPIC 6 (MUST-HAVEs) + SHOULD-HAVEs across all Epics | EPIC 5 + EPIC 6 REQ packages → Dev begins results + AI fix module |
| Week 5 | Jun 2 – Jun 6 | NICE-TO-HAVE stubs + full REQ review + buffer | All REQ packages finalized and reviewed → Dev/Test full coverage confirmed |

---

## COMPLEXITY DEFINITION

> **Purpose:** Complexity levels are pre-classified per User Story as input to sprint planning. The Development team uses these as a starting anchor for Planning Poker to finalize Story Point commitments. Complexity reflects **technical implementation difficulty**, not business value.

| Level | Story Points | Criteria |
|---|---|---|
| **Complex** | 8 – 13 | AI/LLM Agent integration (prompt engineering, multi-agent orchestration A1→A2→A3→A4) / Real-time processing (WebSocket, streaming log, live pipeline status) / External system integration (Git clone, Playwright runner dispatch, webhook) / Cross-cutting business rules (approval gate, version/dedup logic, schema validation pipeline) / Complex UI state (multi-panel layout, inline editor, diff viewer, pipeline stepper with retry logic) / Async background jobs with retry + fallback handling / Distributed state management across BE + AI layer |
| **Medium** | 3 – 5 | Standard CRUD with moderate business logic and validation / Single-level state machine (e.g. Draft → In Review → Approved → Archived) / Filtering + sorting + pagination + search / API-backed form with moderate validation / Single AI trigger with no orchestration (read-only output display only) / Notification or toast trigger / Moderate UI components: modal, drawer, expandable panel, chart rendering |
| **Simple** | 1 – 2 | Basic CRUD: create / edit / delete with simple form / Read-only display: list, detail view, static panel / Toggle, switch, copy-to-clipboard, download button / Navigation and routing setup / Basic form with standard field validation (required fields, format check) |

---

## PRIORITY TIER CLASSIFICATION

> **Purpose:** Priority tiers define which User Stories are in-scope for the 2-month PoC delivery window (May 1 – June 30, 2026). Classification is governed by a single question: *"Does the absence of this story prevent the E2E pipeline from being demonstrated to the client?"*
>
> **PoC Success Metric (from SOW):** *"Validate a continuous flow of auto-generate → run → result review → improvement suggestions."* All MUST-HAVE stories are the minimum set required to satisfy this metric.

| Tier | Criteria |
|---|---|
| **MUST-HAVE** | The E2E pipeline (Source Code Analysis → Scenario Generation → Test Case Generation → Playwright Execution → Result Review → AI Fix Suggestion) **cannot be demonstrated** without this story. Includes all AI Agents (A1–A4), core execution paths, result viewing, and all platform configuration required for the system to operate. |
| **SHOULD-HAVE** | Significantly improves output quality, UX, or team workflow, but the pipeline can be demonstrated without it. Implement after all MUST-HAVE stories are delivered if sprint capacity allows. |
| **NICE-TO-HAVE** | Production-grade governance, bulk operations, advanced analytics, or UI polish. No impact on PoC technical demonstration. Defer to post-PoC or Phase 2. |

---

## EPIC 1: Test Scenario Lifecycle Management

| ID | User Story Title | Description & Business Value (Strict Formatting) | Complexity | Priority Tier | Clarification (Study / Meeting) | Create Requirement Document |
|---|---|---|---|---|---|---|
| US-1.1 | View Scenario List | AS A QA Engineer, I WANT to view a paginated list of all test scenarios with filters by module, status, and generation source, SO THAT I can quickly locate and assess existing test coverage for a given feature. | Medium | MUST-HAVE | 2h | 2.5h |
| US-1.2 | Create Scenario Manually | AS A QA Engineer, I WANT to manually create a test scenario with metadata including title, description, module, type, and priority, SO THAT I can define test coverage for cases that AI generation may not fully address. | Simple | NICE-TO-HAVE | 1h | stub |
| US-1.3 | Edit Scenario | AS A QA Engineer, I WANT to edit an existing test scenario's details and metadata, SO THAT I can refine AI-generated or manually created scenarios to improve accuracy. | Simple | MUST-HAVE | 1h | 1.5h |
| US-1.4 | Delete Scenario | AS A QA Engineer, I WANT to delete a test scenario that is no longer relevant, SO THAT the scenario list remains clean and reflects only active testing scope. | Simple | NICE-TO-HAVE | 0.5h | stub |
| US-1.5 | AI-Generate Scenarios from Source Code | AS A QA Engineer, I WANT to trigger AI generation of test scenarios by providing a source code path and optional specification documents, SO THAT test coverage is automatically derived from the actual codebase without manual analysis effort. <br/><br/>**Acceptance Criteria:** <br/>(1) Agent A2 must assign a Priority value (P0 / P1 / P2 / P3) to every generated scenario based on the following rules derived from Agent A1 source analysis: <br/>— **P0**: function belongs to Auth / Payment / Session / Security domain, OR spec document contains keywords: `critical`, `must`, `compliance`, `SLA`. <br/>— **P1**: function is part of a core business flow (Order, Checkout, Booking, Transaction), OR performs a data-write operation (Create / Update / Delete) on critical entities, OR has high dependency depth (called by 3+ other classes/components). <br/>— **P2**: function is a Read / Search / Filter / Display operation with low dependency depth. <br/>— **P3**: function relates to UI formatting, user preferences, or cosmetic/non-functional behavior. <br/>(2) AI-assigned priority is editable by the user after generation. The UI must visually distinguish AI-assigned priority from user-set priority via a sparkle icon ✦ on AI-assigned badges. <br/>(3) Hovering over an AI-assigned priority badge shows a tooltip explaining which signals triggered that priority level (e.g. "Auth-critical function · High dependency depth · 'must' keyword in spec"). <br/>(4) If no signal matches any rule, default to **P2**. <br/>(5) Priority assignment is applied per scenario, not per file. | Complex | MUST-HAVE | 3h | 4h |
| US-1.6 | View Scenario Detail with Source Reference | AS A QA Engineer, I WANT to view a scenario's full detail including its mapped source code file, function, or component reference, SO THAT I can trace the relationship between test design and implementation. | Simple | MUST-HAVE | 1h | 1.5h |
| US-1.7 | Manage Scenario Status Workflow | AS A QA Lead, I WANT to transition a scenario through statuses (Draft → In Review → Approved → Archived), SO THAT only reviewed and approved scenarios proceed to test case generation and execution. | Medium | SHOULD-HAVE | 2h | 2.5h |
| US-1.8 | Version & Deduplicate Scenarios on Regeneration | AS A QA Engineer, I WANT the system to detect duplicate scenarios and apply versioning when scenarios are regenerated (including via Generate & Run Full Pipeline), SO THAT existing reviewed and approved work is never silently overwritten and I can compare or merge changes deliberately. 

**Acceptance Criteria:** 
(1) Duplicate detection is based on matching source file path + scenario title hash. 
(2) If the generated scenario has no match in the database → INSERT as new item with status `Draft`. 
(3) If a match exists with status `Draft` or `In Review` → create a new version (v2, v3, …) linked to the same scenario ID; the previous version is retained and the user can compare and decide to keep or discard either version. 
(4) If a match exists with status `Approved` → do NOT overwrite; instead create a `Suggested Update` record linked to the approved scenario; a QA Lead notification or badge appears prompting review; the QA Lead can `Accept` (promotes to new approved version) or `Reject` (discards the suggestion). 
(5) At the end of a pipeline run, the progress summary shows a count of: new scenarios created, new versions created, suggested updates pending review. 
(6) Rollback: a QA Engineer can revert any scenario to a previous version from the version history panel. | Complex | NICE-TO-HAVE | 2h | stub |

---

## EPIC 2: Test Case Lifecycle Management

| ID | User Story Title | Description & Business Value (Strict Formatting) | Complexity | Priority Tier | Clarification (Study / Meeting) | Create Requirement Document |
|---|---|---|---|---|---|---|
| US-2.1 | View Test Case List | AS A QA Engineer, I WANT to view a searchable and filterable list of all test cases grouped by scenario, status, and priority, SO THAT I can manage and monitor detailed test coverage efficiently. | Medium | MUST-HAVE | 2h | 2.5h |
| US-2.2 | AI-Generate Test Cases from Scenario | AS A QA Engineer, I WANT to trigger AI generation of detailed test cases (including steps, input data, and expected results) from an approved test scenario, SO THAT I can rapidly build executable test assets without writing each case manually. | Complex | MUST-HAVE | 3h | 4h |
| US-2.3 | Create Test Case Manually | AS A QA Engineer, I WANT to manually create a test case linked to a scenario with preconditions, priority, and step-by-step details, SO THAT I can supplement AI-generated cases with domain-specific knowledge. | Simple | NICE-TO-HAVE | 1h | stub |
| US-2.4 | Edit Test Case | AS A QA Engineer, I WANT to edit a test case's metadata and step details, SO THAT I can correct or enhance AI-generated content before execution. | Simple | MUST-HAVE | 1h | 1.5h |
| US-2.5 | Edit Test Steps Inline | AS A QA Engineer, I WANT to add, edit, reorder, and delete individual test steps within a test case using an inline table editor, SO THAT I can precisely define the action, input data, and expected result for each step. | Medium | SHOULD-HAVE | 2h | 2.5h |
| US-2.6 | Delete Test Case | AS A QA Engineer, I WANT to delete a test case that is obsolete or duplicated, SO THAT the test suite remains relevant and maintainable. | Simple | NICE-TO-HAVE | 0.5h | stub |
| US-2.7 | Map Test Case to Requirement or Feature | AS A PM/BA, I WANT to link a test case to a specific requirement or feature identifier, SO THAT I can assess requirement-level test coverage and identify gaps. | Simple | NICE-TO-HAVE | 1h | stub |
| US-2.8 | Bulk Approve Test Cases | AS A QA Lead, I WANT to select multiple test cases and approve or archive them in a single action, SO THAT I can efficiently manage large sets of generated test cases without processing each one individually. | Medium | NICE-TO-HAVE | 1h | stub |
| US-2.9 | Bulk Regenerate Test Cases | AS A QA Engineer, I WANT to select multiple test cases and trigger AI regeneration for all of them, SO THAT I can refresh outdated test cases when the source code or scenarios have changed. | Complex | NICE-TO-HAVE | 2h | stub |

---

## EPIC 3: AI-Powered Test Generation Pipeline

| ID | User Story Title | Description & Business Value (Strict Formatting) | Complexity | Priority Tier | Clarification (Study / Meeting) | Create Requirement Document |
|---|---|---|---|---|---|---|
| US-3.1 | Analyze Source Code Structure | AS A QA Engineer, I WANT the AI Agent to parse and understand the structure of Java/Spring Boot backend code and React frontend code (endpoints, methods, components, validations), SO THAT it has accurate context to generate meaningful test scenarios. | Complex | MUST-HAVE | 3h | 4h |
| US-3.2 | Analyze Functional Specifications | AS A QA Engineer, I WANT the AI Agent to accept functional specification or design documents as additional context alongside source code, SO THAT generated scenarios reflect both implementation details and business requirements. | Medium | SHOULD-HAVE | 2h | 2.5h |
| US-3.3 | Generate Happy Path Scenarios | AS A QA Engineer, I WANT the AI Agent to generate test scenarios covering standard successful user flows (happy paths), SO THAT core functionality is validated automatically. | Complex | MUST-HAVE | 3h | 4h |
| US-3.4 | Generate Edge Case and Boundary Scenarios | AS A QA Engineer, I WANT the AI Agent to generate test scenarios for edge cases, boundary conditions, and exception handling paths, SO THAT the test suite covers non-obvious failure modes that manual analysis might miss. | Complex | SHOULD-HAVE | 3h | 4h |
| US-3.5 | Validate AI Output Against Schema | AS A QA Lead, I WANT every AI-generated scenario and test case to be validated against a predefined JSON schema before being saved to the database, SO THAT malformed or incomplete outputs are rejected and do not corrupt the test data. | Medium | MUST-HAVE | 2h | 2.5h |
| US-3.6 | Review AI Generation Confidence | AS A QA Engineer, I WANT to see a confidence indicator or quality note alongside each AI-generated scenario, SO THAT I can prioritize manual review on low-confidence items. <br/><br/>**Acceptance Criteria:** <br/>(1) Every AI-generated scenario must have a Confidence level: `High`, `Medium`, or `Low`. Confidence is a 3-tier label derived from proxy signals at generation time — no extra LLM call is required. <br/>(2) Confidence level is calculated using the following rules: <br/>— **High**: source file has full function signatures (non-minified, with parameter names and return types) AND a spec document was attached (US-3.2) AND the generated output passed schema validation without corrections (US-3.5). <br/>— **Medium**: source file is parseable but no spec document was attached, OR schema validation passed with minor corrections (1–2 fields auto-filled). <br/>— **Low**: source file is sparse or minified (function body < 5 lines or no parameter names) AND no spec document was attached, OR schema validation required significant corrections (3+ fields). <br/>(3) The Confidence badge is displayed as a dedicated column in the Scenarios table: `● High` (green) / `◐ Medium` (yellow) / `○ Low` (red). Badge is shown only for AI-generated rows; Manual rows show `—`. <br/>(4) Hovering over a Confidence badge shows a one-line tooltip identifying which signals contributed to the score (e.g. "Well-documented source + spec attached" / "No spec doc, partial schema pass" / "Sparse source, no spec, schema corrections applied"). <br/>(5) When a scenario row is opened in the detail panel, an info box labeled "Generation Quality Note" is displayed at the top of the panel above scenario content, containing a 1–2 sentence natural language explanation of the confidence level. This box is shown only for AI-generated scenarios, never for manually created ones. <br/>(6) Confidence level is recalculated if the scenario is regenerated. It is NOT recalculated when the user manually edits the scenario. | Medium | NICE-TO-HAVE | 2h | stub |

---

## EPIC 4: Playwright Test Automation & Execution

| ID | User Story Title | Description & Business Value (Strict Formatting) | Complexity | Priority Tier | Clarification (Study / Meeting) | Create Requirement Document |
|---|---|---|---|---|---|---|
| US-4.1 | AI-Generate Playwright JSON from Test Case | AS A QA Engineer, I WANT to trigger AI generation of a Playwright-compatible JSON test file from an approved test case, SO THAT test cases are automatically translated into executable automation artifacts. | Complex | MUST-HAVE | 3h | 4h |
| US-4.2 | View Playwright JSON | AS A QA Engineer, I WANT to view the generated Playwright JSON in a syntax-highlighted editor, SO THAT I can inspect the automation logic before executing it. | Simple | MUST-HAVE | 1h | 1.5h |
| US-4.3 | Edit Playwright JSON | AS A QA Engineer, I WANT to manually edit the Playwright JSON content (selectors, actions, assertions), SO THAT I can fix or refine the AI-generated automation script for specific UI structures. | Medium | MUST-HAVE | 2h | 2.5h |
| US-4.4 | Execute Single Playwright Test | AS A QA Engineer, I WANT to trigger execution of a single Playwright test and see its status transition from Queued to Running to Pass/Fail, SO THAT I can validate individual test cases against the target application. **Acceptance Criteria:** (1) Clicking [Dispatch to Runner] opens a pre-flight modal before execution starts. (2) Modal requires user to select run mode: `Silent Run` (headless, logs + screenshots, default) or `Recorded Run` (logs + screenshots + video). (3) Modal displays Target Branch and current Environment Profile for confirmation. (4) After confirming, test status transitions: `Queued → Running → Pass / Fail`. (5) Runner Data Stream panel shows live log output during execution. (6) On `Recorded Run`, video file is saved to the configured Video Storage Path (US-4.10). (7) If no Video Storage Path is configured and user selects `Recorded Run`, modal shows inline warning and blocks dispatch until path is set. | Complex | MUST-HAVE | 3h | 4h |
| US-4.5 | Execute Batch Playwright Tests | AS A QA Lead, I WANT to select and execute multiple Playwright tests in a single batch run, SO THAT I can validate an entire feature or module's test suite in one action. | Complex | NICE-TO-HAVE | 2h | stub |
| US-4.6 | View Real-Time Execution Log | AS A QA Engineer, I WANT to view the execution log of a running or completed Playwright test in near real-time, SO THAT I can monitor progress and identify failures as they occur. | Complex | SHOULD-HAVE | 2h | 2.5h |
| US-4.7 | View Execution Screenshots | AS A QA Engineer, I WANT to view screenshots captured during Playwright test execution (especially on failure), SO THAT I can visually confirm what the application looked like at the point of failure. | Simple | MUST-HAVE | 1h | 1.5h |
| US-4.8 | View Execution Trace | AS A QA Engineer, I WANT to access the Playwright trace file for a completed execution, SO THAT I can step through the test timeline for detailed debugging. | Medium | NICE-TO-HAVE | 1h | stub |
| US-4.9 | View Execution History | AS A QA Lead, I WANT to view the history of all executions for a Playwright test including timestamp, duration, browser type, and pass/fail status, SO THAT I can track test stability and regression trends over time. | Medium | NICE-TO-HAVE | 1h | stub |
| US-4.10 | Configure Test Environment | AS A QA Lead, I WANT to configure the test execution environment settings (base URL, browser type, viewport size, timeouts, retry, screenshot mode, video storage path), SO THAT tests can be run against different environments without modifying test scripts. **Acceptance Criteria:** (1) Fields: Base URL, Browser (Chromium/Firefox/WebKit), Viewport Width/Height, Default Timeout (ms), Navigation Timeout (ms), Retry on Failure (0–3). (2) Screenshot Mode radio: `On Failure Only` (default) / `Always` / `Never`. (3) Video Storage Path field is required when `Recorded Run` mode is used (linked to Dispatch modal). (4) Settings persist per environment profile. | Medium | MUST-HAVE | 2h | 2.5h |
| US-4.11 | Convert Playwright JSON to Executable Script | AS A QA Engineer, I WANT the system to automatically convert the Playwright JSON into a runnable `.spec.ts` file via a JSON-to-Script converter, SO THAT the Playwright Runner can execute it natively without manual script writing. | Medium | MUST-HAVE | 2h | 2.5h |
| US-4.12 | Generate & Run Full Pipeline | AS A QA Lead, I WANT to manually trigger a complete automated pipeline from the configured source scope (source analysis → scenario generation → test case generation → Playwright JSON generation → execution → result collection) and view the real-time progress of each stage, SO THAT I can validate the PoC end-to-end flow in one action without executing each step separately. **Acceptance Criteria:** (1) Primary action label is [Generate & Run Full Pipeline] and is available in the Playwright module header, not on the Dashboard. (2) Clicking the action opens a pre-flight modal requiring Source Root Path / scope, Target Branch, and Run Mode: `Silent Run` (default) or `Recorded Run`. (3) Confirming the modal starts a fresh pipeline run against the selected source scope; scenarios, test cases, and Playwright JSON are newly generated for that run rather than only reusing existing artifacts; duplicate handling follows US-1.8. (4) Stage order is fixed: Agent A1 Code Understanding → Agent A2 Scenario Generation → Agent A2 Test Case Generation → Agent A3 Playwright JSON Generation → JSON-to-Script Conversion + Runner Execution → Result Collection. (5) Progress stepper shows each stage as `Queued`, `Running`, `Completed`, or `Failed`, with current-stage detail and a count of artifacts produced so far. (6) **Stage failure handling:** when any stage fails, the pipeline stops immediately at that stage; all artifacts successfully produced by previous stages are preserved in the database and are NOT rolled back; the failed stage is highlighted in red with a clear error message and error type. (7) On stage failure, the user is presented with three actions: `[Retry from this stage]` (re-runs only from the failed stage onwards, skipping already-completed stages and reusing their artifacts), `[Retry full pipeline]` (reruns the entire pipeline from Stage 1), and `[Dismiss & review partial results]` (exits the progress view and lets the user inspect whatever was generated before the failure). (8) **Distinction between runner crash and test failure:** a runner infrastructure error (crash, timeout, script syntax error) is treated as a stage failure and surfaces `[Retry from this stage]`; a test result of `FAILED` (the runner executed successfully but assertions did not pass) is NOT a pipeline failure — the pipeline continues to Result Collection normally. (9) If test execution finishes with one or more FAILED test results, Agent A4 is auto-triggered asynchronously per US-6.1. (10) On pipeline completion, the user can open the generated run directly in Results & QA. (11) This action is distinct from [Dispatch to Runner], which executes a single existing Playwright payload. | Complex | MUST-HAVE | 3h | 4h |

---

## EPIC 5: Test Result Review & Quality Assurance

| ID | User Story Title | Description & Business Value (Strict Formatting) | Complexity | Priority Tier | Clarification (Study / Meeting) | Create Requirement Document |
|---|---|---|---|---|---|---|
| US-5.1 | View Result Dashboard | AS A QA Lead, I WANT to view a dashboard showing total test runs, pass/fail/skip counts, pass rate percentage, and trend charts, SO THAT I can assess overall test quality and project health at a glance. | Medium | MUST-HAVE | 2h | 2.5h |
| US-5.2 | View Recent Failures | AS A QA Engineer, I WANT to see a list of recently failed tests on the dashboard, SO THAT I can quickly prioritize investigation of the most recent regressions. | Simple | MUST-HAVE | 1h | 1.5h |
| US-5.3 | Drill Down into Failure Detail | AS A QA Engineer, I WANT to click on a failed test result and see the specific failed step, error message, screenshot, and execution log, SO THAT I can diagnose the root cause of the failure. | Medium | MUST-HAVE | 2h | 2.5h |
| US-5.4 | Assign Reviewer to Result | AS A QA Lead, I WANT to assign a reviewer to a test result, SO THAT accountability for result verification is clearly defined. | Simple | NICE-TO-HAVE | 0.5h | stub |
| US-5.5 | Submit Review Comment | AS A QA Engineer, I WANT to add a comment to a test result explaining my assessment (e.g., confirmed bug, false positive, environment issue), SO THAT the review history is documented for team visibility. | Simple | NICE-TO-HAVE | 0.5h | stub |
| US-5.6 | Approve or Reject Result | AS A QA Lead, I WANT to approve or reject a reviewed test result, SO THAT only validated results feed into project quality metrics and downstream actions. | Medium | NICE-TO-HAVE | 1h | stub |
| US-5.7 | Compare Execution Results | AS A QA Lead, I WANT to compare results between two execution runs of the same test suite, SO THAT I can identify regressions or improvements across builds. | Complex | NICE-TO-HAVE | 2h | stub |
| US-5.8 | Export Test Report | AS A PM/BA, I WANT to export a test execution report in PDF or Excel format, SO THAT I can share testing progress and quality metrics with stakeholders outside the platform. | Medium | NICE-TO-HAVE | 1h | stub |

---

## EPIC 6: AI-Powered Code Fix Suggestions

> **Design Decision (PoC Recommendation):** Agent A4 is auto-triggered immediately after a test execution result is FAILED (async, background job). The UI shows a loading state ("AI is analyzing...") while the LLM processes. If Agent A4 fails or times out, a manual retry button is shown. This avoids unnecessary LLM cost on PASSED results while delivering a seamless experience for FAILED cases.
>
> **Trigger Flow:** `Test FAILED → Backend auto-triggers Agent A4 (async) → UI polls or receives WebSocket push → Suggestion rendered when ready → Fallback: [↺ Retry Analysis] button if Agent fails`
>
> **Auto-commit is DISABLED by design** (confirmed with client: AI plays "Assistant role" only). Developers manually apply suggestions via Download .patch or Copy code.

| ID | User Story Title | Description & Business Value (Strict Formatting) | Complexity | Priority Tier | Clarification (Study / Meeting) | Create Requirement Document |
|---|---|---|---|---|---|---|
| US-6.1 | Auto-Trigger Code Fix Suggestion on Test Failure | AS A QA Engineer, I WANT the system to automatically trigger the AI Code Fix Suggestion Agent in the background immediately after a test execution result is FAILED, SO THAT a code fix suggestion is ready for the developer without requiring a manual action, reducing time-to-fix. **Acceptance Criteria:** (1) Agent A4 is triggered automatically only for FAILED results, not PASSED or SKIPPED. (2) UI shows "AI is analyzing failure and source code..." spinner while processing. (3) Suggestion renders automatically when Agent A4 completes. (4) If Agent A4 fails or exceeds timeout (30s), UI shows [↺ Retry Analysis] button. | Complex | MUST-HAVE | 3h | 4h |
| US-6.2 | View Code Fix Suggestion as Diff | AS A Developer, I WANT to view the AI-suggested code fix in a side-by-side diff view showing original code vs. suggested code with the exact file path and line range (e.g., `src/components/PaymentForm.tsx · Line 8-15`), SO THAT I can clearly understand what change is being proposed and evaluate its correctness without opening my IDE. | Medium | MUST-HAVE | 2h | 2.5h |
| US-6.3 | View Fix Explanation | AS A Developer, I WANT to read the AI-generated analysis explaining why the failure occurred and why the suggested fix is appropriate, SO THAT I can make an informed decision about whether to accept the suggestion. | Simple | MUST-HAVE | 1h | 1.5h |
| US-6.4 | Download .patch File | AS A Developer, I WANT to download a standard Git `.patch` file containing the suggested code fix, SO THAT I can apply it in one terminal command (`git apply <filename>.patch`) at the exact file and line location without manual copy-pasting. **Acceptance Criteria:** (1) Patch file is named `TC-{id}_{filename}_fix.patch`. (2) After download, a toast notification shows the exact `git apply` command to run. (3) Button shows [✓ patch downloaded] success state for 3 seconds after click. | Simple | NICE-TO-HAVE | 0.5h | stub |
| US-6.5 | Copy Suggested Code | AS A Developer, I WANT to copy only the suggested code block to clipboard, SO THAT I can paste it manually into my IDE when I prefer to apply the change myself without using the patch file. | Simple | SHOULD-HAVE | 1h | 1.5h |
| US-6.6 | Accept Code Fix Suggestion | AS A Developer, I WANT to mark a code fix suggestion as accepted after I have applied it, SO THAT the team has a record of which suggestions were adopted and can track fix effectiveness over time. | Simple | NICE-TO-HAVE | 0.5h | stub |
| US-6.7 | Reject Code Fix Suggestion | AS A Developer, I WANT to reject a code fix suggestion with an optional reason, SO THAT the team can identify patterns where AI suggestion quality needs improvement. | Simple | NICE-TO-HAVE | 0.5h | stub |
| US-6.8 | View Suggestion History per Test Result | AS A QA Lead, I WANT to view all code fix suggestions generated for a given test result including their status (pending / accepted / rejected), SO THAT I can track the iteration between testing and code improvement. | Medium | NICE-TO-HAVE | 1h | stub |

---

## EPIC 7: Platform Configuration

> **Scope:** Project-level configuration accessible to QA Lead and above via `/settings`. These settings are required for the platform to function — Git connection, LLM, Playwright environment, and runner parameters. Authentication and navigation are included here as platform foundation.

| ID | User Story Title | Description & Business Value (Strict Formatting) | Complexity | Priority Tier | Clarification (Study / Meeting) | Create Requirement Document |
|---|---|---|---|---|---|---|
| US-7.1 | Authenticate into Platform | AS A QA Engineer, I WANT to log in to the test management platform with secure credentials, SO THAT only authorized team members can access and modify test data. | Medium | MUST-HAVE | 2h | 2.5h |
| US-7.2 | Navigate Platform via Sidebar | AS A QA Engineer, I WANT to navigate between Dashboard, Scenarios, Test Cases, Playwright, Results, and Settings using a persistent sidebar menu, SO THAT I can move between functional areas efficiently. | Simple | MUST-HAVE | 1h | 1.5h |
| US-7.3 | Upload Source Code for Analysis | AS A QA Lead, I WANT to upload a ZIP archive of the target source code and specify the source root path within the archive, SO THAT the AI Agents can access the codebase for analysis and test generation without requiring a live Git connection. <br/><br/>**Acceptance Criteria:** <br/>(1) Settings page exposes a [Upload Source Code] file input accepting `.zip` files only; max file size is 100MB. <br/>(2) On upload, the system extracts the ZIP to a secure temporary working directory; extraction errors (corrupt archive, unsupported format) surface an inline error message. <br/>(3) Source Root Path field is required (e.g. `src/main/java`); after extraction the system validates that this path exists inside the archive and shows inline status: ✓ Path found (`X files detected`) or ✗ Path not found. <br/>(4) The extracted source directory is bound as the input scope for Agent A1; no Git credentials, branch selection, or network connectivity is required. <br/>(5) A previously uploaded source package is displayed with filename, upload timestamp, and file count; user can replace it at any time by uploading a new ZIP. <br/><br/>**PoC Design Note:** In production this would be replaced by a live Git webhook integration. ZIP upload is the intentional PoC simplification — it eliminates all auth/credential complexity while keeping Agent A1 input identical. | Simple | MUST-HAVE | 1h | 1.5h |
| US-7.4 | Configure LLM Provider Settings | AS A QA Lead, I WANT to configure the LLM provider (API key, model selection, temperature, max tokens, request timeout), SO THAT the AI Agents use the approved model with controlled generation parameters. <br/><br/>**Acceptance Criteria:** <br/>(1) Fields: Provider (dropdown: Google Gemini Vertex AI / OpenAI / Azure OpenAI), Model, API Key (masked input), Temperature, Max Tokens, Request Timeout (seconds). <br/>(2) [Test LLM] button sends a minimal test prompt and shows inline status: ✓ LLM Reachable or ✗ Failed with error detail. <br/>(3) Max Tokens and Request Timeout are validated as positive integers before save. | Medium | MUST-HAVE | 2h | 2.5h |
| US-7.5 | Define Playwright JSON Schema | AS A QA Lead, I WANT to view and manage the Playwright JSON schema definition used as the contract between the AI Generator and the Runner, SO THAT the team has a single source of truth for the test format. <br/><br/>**Acceptance Criteria:** <br/>(1) Schema is displayed in a read-only syntax-highlighted JSON editor within the Settings page. <br/>(2) QA Lead can edit the schema and save — the new schema becomes the active validation contract for Agent A3 output (US-3.5). <br/>(3) A [Validate Sample] button allows user to paste a JSON payload and check it against the current schema inline. <br/>(4) Schema version history is maintained; the last 5 versions are accessible. | Medium | NICE-TO-HAVE | 1.5h | stub |
| US-7.6 | Configure Runner Execution Parameters | AS A QA Lead, I WANT to configure runner-level parameters (max concurrent runs, output directory, webhook URL on completion), SO THAT test execution throughput is controlled, output artifacts are stored in a known location, and external systems can be notified when a run finishes. <br/><br/>**Acceptance Criteria:** <br/>(1) Max Concurrent Runs: number input 1–10, default 1. <br/>(2) Output Directory: required text input with folder icon, stores logs/screenshots/traces. <br/>(3) Webhook URL: optional text input; if set, a POST request is sent with run summary JSON on every run completion. <br/>(4) Webhook URL is validated as a well-formed HTTPS URL if provided. | Simple | MUST-HAVE | 1h | 1.5h |

---

## EPIC 8: Web Administration

> **Scope:** Platform-level administration accessible to System Admin only via `/admin`. Covers user governance, system health monitoring, and audit logging. These features do not block daily QA workflows but are required for platform governance and PoC observability.
>
> **Route:** `/admin` — separate from `/settings`. Admin access is role-gated; non-Admin users are redirected to `/dashboard`.

| ID | User Story Title | Description & Business Value (Strict Formatting) | Complexity | Priority Tier | Clarification (Study / Meeting) | Create Requirement Document |
|---|---|---|---|---|---|---|
| US-8.1 | View Admin Overview Dashboard | AS A System Administrator, I WANT to see a landing page when I enter the Admin panel showing a summary of platform health, active users, and recent audit events, SO THAT I can quickly assess the platform state without navigating each section individually. <br/><br/>**Acceptance Criteria:** <br/>(1) Admin Overview is the default landing page at `/admin`. <br/>(2) Shows 4 summary cards: Total Users (active count), Agent Status (All Healthy / X Degraded), Recent Audit Events (last 5 entries), System Uptime. <br/>(3) Each card links to its respective detail section (`/admin/users`, `/admin/health`, `/admin/audit`). <br/>(4) Page is accessible to System Admin role only. Non-Admin users who navigate to `/admin` are redirected to `/dashboard` with a "Insufficient permissions" toast. | Medium | NICE-TO-HAVE | 1h | stub |
| US-8.2 | View System Health and Agent Status | AS A System Administrator, I WANT to view the operational status of backend services, AI agents, and the Playwright runner, SO THAT I can identify and resolve infrastructure issues before they block testing workflows. <br/><br/>**Acceptance Criteria:** <br/>(1) Displays a status card for each component: Backend API, Database, Agent A1, Agent A2, Agent A3, Agent A4, Playwright Runner. <br/>(2) Each card shows: status badge (● Online / ⚠ Degraded / ✗ Offline), last ping timestamp, and average response time (ms). <br/>(3) Agent cards additionally show: current queue depth (jobs waiting) and last job completed timestamp. <br/>(4) [↺ Refresh] button triggers a live ping to all components and updates statuses. <br/>(5) If any component is Degraded or Offline, an alert banner appears at the top of the Admin panel visible from all `/admin` sub-pages. | Medium | NICE-TO-HAVE | 1.5h | stub |
| US-8.3 | Manage User Roles and Permissions | AS A System Administrator, I WANT to invite users, assign roles (QA Engineer / QA Lead / Developer / PM/BA / Admin), and deactivate accounts, SO THAT platform access is controlled according to each team member's responsibility. <br/><br/>**Acceptance Criteria:** <br/>(1) User list table shows: Avatar, Name, Email, Role (badge), Last Login, Status (Active / Inactive). <br/>(2) [+ Invite User] opens a modal: Email input + Role dropdown (QA Engineer / QA Lead / Developer / PM/BA / Admin) + [Send Invite] button. An email invitation is sent; invited user appears in list with status "Pending". <br/>(3) Clicking a user row opens an Edit panel: change Role dropdown, toggle Active/Inactive status. <br/>(4) Deactivating a user immediately revokes their session and blocks login. <br/>(5) A Role Permissions matrix is displayed below the user list showing which roles can access which modules (read-only reference table). <br/>(6) Admin cannot deactivate their own account. | Medium | NICE-TO-HAVE | 1.5h | stub |
| US-8.4 | View Audit Log | AS A System Administrator, I WANT to view a chronological log of all significant platform actions (who did what and when), SO THAT I can trace changes, investigate issues, and demonstrate governance to stakeholders. <br/><br/>**Acceptance Criteria:** <br/>(1) Audit log displays entries in reverse chronological order with: timestamp, user avatar + name, action type (label), and target entity (e.g. "Approved Scenario SCN-003" / "Changed LLM config" / "Dispatched Runner for TC-1042"). <br/>(2) Filterable by: User (dropdown), Action Type (Generate / Approve / Execute / Configure / Auth / Admin), Date Range (Today / Last 7 Days / Last 30 Days / Custom). <br/>(3) Each log entry is expandable to show full detail: before/after values for config changes, affected entity ID, IP address. <br/>(4) [↓ Export Audit Log] downloads a CSV file of the currently filtered log entries. <br/>(5) Log entries are immutable — no user can delete or modify audit records. | Medium | NICE-TO-HAVE | 1.5h | stub |

---

## SUMMARY

| Epic | Total US | MUST-HAVE | SHOULD-HAVE | NICE-TO-HAVE | Clarification Total | Req Doc Total | BA Total |
|---|---|---|---|---|---|---|---|
| EPIC 1: Test Scenario Lifecycle Management | 8 | 4 | 1 | 3 | 13h | 14h | 27h |
| EPIC 2: Test Case Lifecycle Management | 9 | 3 | 1 | 5 | 11.5h | 12.5h | 24h |
| EPIC 3: AI-Powered Test Generation Pipeline | 6 | 3 | 2 | 1 | 15h | 17h | 32h |
| EPIC 4: Playwright Test Automation & Execution | 12 | 8 | 1 | 3 | 21h | 23.5h | 44.5h |
| EPIC 5: Test Result Review & Quality Assurance | 8 | 3 | 0 | 5 | 9.5h | 9.5h | 19h |
| EPIC 6: AI-Powered Code Fix Suggestions | 8 | 3 | 1 | 4 | 9.5h | 10h | 19.5h |
| EPIC 7: Platform Configuration | 6 | 5 | 0 | 1 | 9.5h | 10.5h | 20h |
| EPIC 8: Web Administration | 4 | 0 | 0 | 4 | 5.5h | — | 5.5h |
| **TOTAL** | **61** | **29** | **6** | **26** | **94.5h** | **97h** | **191h** |

> **Capacity check:** 191h total vs. 200h available (1 BA × 40h/week × 5 weeks). **Utilization: ~95.5%** — within budget with ~9h buffer for ad-hoc stakeholder meetings and cross-team alignment.
>
> **`stub`** = lightweight requirements stub only (title, actor, 2–3 bullet AC). Full elaboration deferred to Phase 2. Stub effort (~0.5–1h each) is already absorbed into the Clarification column.

---

## SPRINT MAPPING RECOMMENDATION

| Sprint | Duration | Epics / Stories in Scope |
|---|---|---|
| Sprint 1 | 05/01 ~ 05/14 | EPIC 7 (US-7.1 ~ 7.6), EPIC 8 (US-8.1 ~ 8.4), EPIC 1 (US-1.1 ~ 1.4), EPIC 2 (US-2.1) |
| Sprint 2 | 05/15 ~ 05/31 | EPIC 3 (US-3.1 ~ 3.6), EPIC 1 (US-1.5 ~ 1.8), EPIC 2 (US-2.2 ~ 2.9) |
| Sprint 3 | 06/01 ~ 06/15 | EPIC 4 (US-4.1 ~ 4.12), EPIC 5 (US-5.1 ~ 5.3) |
| Sprint 4 | 06/16 ~ 06/30 | EPIC 6 (US-6.1 ~ 6.8), EPIC 5 (US-5.4 ~ 5.8) |

> **WBS Update (2026-04-18):** EPIC 7 restructured from "Platform Foundation & Administration" → **"Platform Configuration"** (6 US, QA Lead scope, `/settings`). US-7.6 (System Health) and US-7.7 (User Roles) moved out. US-7.8 renumbered to US-7.6. New **EPIC 8: Web Administration** added (4 US, Admin-only, `/admin`): US-8.1 Admin Overview Dashboard, US-8.2 System Health & Agent Status (moved from US-7.6), US-8.3 Manage User Roles (moved from US-7.7 with expanded AC), US-8.4 Audit Log (new). US-7.3, US-7.4, US-7.5 AC expanded. Total stories updated: 61.
