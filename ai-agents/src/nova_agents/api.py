"""FastAPI entry point for the NOVA AI Agent service.

Exposes endpoints consumed by the Spring Boot backend. Every request
that triggers LLM work must carry an X-User-Action-ID header so the
token-tracking hierarchy (user_action -> pipeline_run -> llm_call)
stays intact. See NOVA_EXECUTION_PLAN.md §9.3.
"""

from __future__ import annotations

from contextlib import asynccontextmanager
from typing import Annotated

import structlog
from fastapi import FastAPI, Header, HTTPException, Request
from fastapi.middleware.cors import CORSMiddleware
from fastapi.responses import JSONResponse
from pydantic import BaseModel, Field

from nova_agents import __version__
from nova_agents.audit import emit_audit
from nova_agents.config import settings
from nova_agents.llm import get_llm_provider
from nova_agents.llm.cost_guard import CostCapExceeded
from nova_agents.logging import configure_structlog

log = structlog.get_logger()


# --- Lifespan --------------------------------------------------------------

@asynccontextmanager
async def lifespan(app: FastAPI):
    # P2-S5: configure structlog with PII redaction before the first log
    # line goes out. Idempotent — safe if uvicorn re-imports this module
    # under --reload.
    configure_structlog()
    log.info("ai-agents starting", version=__version__, service=settings.service_name)
    # TODO Sprint 1: init DB pool, Redis client, LLM factories, LangGraph compiled graphs
    yield
    log.info("ai-agents stopping")


app = FastAPI(
    title="NOVA AI Agent Service",
    description="LangGraph orchestration for A1-A4 agents.",
    version=__version__,
    lifespan=lifespan,
    docs_url="/docs",
    redoc_url="/redoc",
)

app.add_middleware(
    CORSMiddleware,
    allow_origins=["http://localhost:8080", "http://backend:8080"],
    allow_methods=["GET", "POST"],
    allow_headers=["*"],
)


# --- Cross-cutting exception handlers --------------------------------------

@app.exception_handler(CostCapExceeded)
async def cost_cap_exception_handler(
    request: Request,
    exc: CostCapExceeded,
) -> JSONResponse:
    """P2-S2.1 — turn cost-cap trips into a structured 429 the BE can show.

    The 429 here is fatal for the current user_action — the orchestrating
    BE service should treat it as a non-recoverable failure (the same way
    it treats a rate limit). Mark the user_action FAILED, surface the cap
    + projected number to the user so they can either bump the cap or
    split the run into smaller pieces.
    """
    log.warning(
        "api.cost_cap_429",
        agent=exc.agent,
        projected_usd=exc.projected_usd,
        cap_usd=exc.cap_usd,
        path=request.url.path,
    )
    return JSONResponse(
        status_code=429,
        content={
            "code": "cost_cap_exceeded",
            "agent": exc.agent,
            "projectedUsd": exc.projected_usd,
            "capUsd": exc.cap_usd,
            "reason": exc.reason,
            "message": str(exc),
        },
    )


# --- Health ----------------------------------------------------------------

@app.get("/health", tags=["meta"])
async def health() -> dict[str, str]:
    return {"status": "ok", "version": __version__}


# --- A1: Source analysis ---------------------------------------------------

class AnalyzeSourceRequest(BaseModel):
    source_upload_id: str | None = Field(
        None, description="Upload UUID as created by backend POST /api/source/upload")
    source_path: str | None = Field(
        None, description="Filesystem / MinIO object key to extracted source root")
    source_root_path: str | None = Field(
        None, description="Relative path inside the archive, e.g. src/main/java")
    spec_doc_path: str | None = Field(
        None, description="Optional spec document path")
    target_module: str | None = None


@app.post("/agents/a1/analyze", tags=["agents"])
async def analyze_source(
    req: AnalyzeSourceRequest,
    x_user_action_id: Annotated[str, Header(alias="X-User-Action-ID")],
) -> dict:
    """A1 Source Code Analyzer.

    Two modes:
      * ``LLM_MOCK_MODE=true``  -> MockLlmProvider returns the fixture
        CodeMap. Used for dev/CI without a real source archive uploaded.
      * ``LLM_MOCK_MODE=false`` -> P2-S2.3 Tree-sitter walk over the
        uploaded ZIP via the BE's /api/internal/source-archive endpoint,
        followed by Gemini enrichment in a future P2-S3 iteration.

    Either way the response shape is stable: ``{codeMap, provider, model}``.
    """
    prompt_version = "a1-v1"
    if settings.llm_mock_mode:
        return await _analyze_source_mock(req, x_user_action_id, prompt_version)
    return await _analyze_source_treesitter(req, x_user_action_id)


async def _analyze_source_mock(
    req: AnalyzeSourceRequest,
    x_user_action_id: str,
    prompt_version: str,
) -> dict:
    provider = get_llm_provider("A1")
    try:
        result = await provider.invoke(
            agent="A1",
            prompt_version=prompt_version,
            system_prompt="You are a source code analyzer. Produce a CodeMap.",
            user_prompt=f"source_root_path={req.source_root_path or ''}",
            max_output_tokens=8000,
            temperature=0.2,
            user_action_id=x_user_action_id,
        )
        await emit_audit(
            user_action_id=x_user_action_id,
            agent="A1",
            response=result,
            prompt_version=prompt_version,
            stage_name="A1",
        )
        return {"codeMap": result.content, "provider": result.provider, "model": result.model}
    except Exception as e:
        log.exception("a1.analyze_failed")
        raise HTTPException(status_code=500, detail=f"A1 failed: {e}") from e


async def _analyze_source_treesitter(
    req: AnalyzeSourceRequest,
    x_user_action_id: str,
) -> dict:
    """Real-mode A1: pull the uploaded ZIP from BE, run Tree-sitter, emit
    a synthetic llm_audit row tagged provider=treesitter so the action
    still shows up in the §9.3 hierarchy at zero cost."""
    if not req.source_upload_id:
        raise HTTPException(
            status_code=400,
            detail="source_upload_id is required when LLM_MOCK_MODE=false",
        )

    # Lazy imports so mock-mode containers never need the heavy deps.
    import json as _json
    import time as _time
    from nova_agents.agents.a1 import get_a1
    from nova_agents.llm.base import LlmResponse

    start = _time.monotonic()
    zip_bytes = await _fetch_source_archive(req.source_upload_id)

    try:
        a1 = get_a1()
        code_map = a1.analyze_zip(
            zip_bytes,
            req.source_root_path or "",
            req.target_module,
        )
    except Exception as e:
        log.exception("a1.treesitter_failed", source_upload_id=req.source_upload_id)
        raise HTTPException(status_code=500, detail=f"Tree-sitter A1 failed: {e}") from e

    duration_ms = int((_time.monotonic() - start) * 1000)
    serialized = _json.dumps(code_map)
    # Synthetic audit row for the Tree-sitter pass — no LLM was actually
    # called but the row keeps the Usage page complete and lets ops
    # graph A1 latency.
    await emit_audit(
        user_action_id=x_user_action_id,
        agent="A1",
        response=LlmResponse(
            content=code_map,
            raw_text=serialized,
            input_tokens=len(zip_bytes) // 4,
            output_tokens=len(serialized) // 4,
            cached_tokens=0,
            cost_usd=0.0,
            cached_hit=False,
            model="treesitter-java-1.0",
            provider="treesitter",
            duration_ms=duration_ms,
        ),
        prompt_version="a1-treesitter-v1",
        stage_name="A1_TREESITTER",
    )

    # P2-S4: Gemini enrichment pass. Tree-sitter owns the structural
    # truth (modules / classes / endpoints / dependencyGraph); Gemini
    # only refines the human-friendly fields (`description` per module,
    # `domainClassification` reassignment). Failures are swallowed so a
    # Gemini outage doesn't prevent A1 from returning the structural
    # CodeMap.
    enriched = await _enrich_codemap_with_gemini(
        code_map, x_user_action_id
    )
    return {
        "codeMap": enriched,
        "provider": "treesitter+google_vertex",
        "model": "treesitter-java-1.0+gemini-2.5-pro",
    }


async def _enrich_codemap_with_gemini(
    code_map: dict,
    user_action_id: str,
) -> dict:
    """Ask Gemini 2.5 Pro to fill module descriptions and refine
    domain classification. Returns the original CodeMap when the
    LLM call fails so the caller keeps a valid structural map."""
    try:
        provider = get_llm_provider("A1")
    except Exception as e:
        log.warning("a1.enrich_provider_unavailable", error=str(e))
        return code_map

    # Compact prompt — full CodeMap can be large, but for the enrichment
    # task we only need module + class names + endpoint paths.
    summary = {
        "modules": [
            {"name": m.get("name"), "path": m.get("path"), "classes": m.get("classes", [])}
            for m in code_map.get("modules", [])
        ],
        "endpoints": [
            {"verb": e.get("httpMethod"), "path": e.get("path"),
             "module": e.get("module"), "handler": e.get("handlerClass")}
            for e in code_map.get("endpoints", [])
        ],
        "componentNames": [c.get("name") for c in code_map.get("components", [])],
    }
    system_prompt = (
        "You are a code-context enrichment agent. Given a structural CodeMap "
        "extracted from a source archive, fill in:\n"
        "  - One short (<=80 char) sentence describing what each module does.\n"
        "  - Reassign each class into one of: auth, payment, session, "
        "business, ui — based on the class name and the endpoints/handlers "
        "it owns.\n"
        "Return JSON: { \"moduleDescriptions\": {moduleName: description}, "
        "\"domainClassification\": {domain: [className, ...]} }. Use only "
        "domains listed above. Do NOT invent module names or classes that "
        "aren't in the input."
    )
    try:
        result = await provider.invoke(
            agent="A1",
            prompt_version="a1-gemini-enrich-v1",
            system_prompt=system_prompt,
            user_prompt=str(summary),
            max_output_tokens=2000,
            temperature=0.1,
            user_action_id=user_action_id,
        )
        await emit_audit(
            user_action_id=user_action_id,
            agent="A1",
            response=result,
            prompt_version="a1-gemini-enrich-v1",
            stage_name="A1_GEMINI_ENRICH",
        )
    except CostCapExceeded:
        # The cost guard tripped — propagate so the API layer turns it
        # into a 429 just like any other agent. The Tree-sitter map
        # itself is fine but the user explicitly hit their cap.
        raise
    except Exception as e:
        log.warning("a1.enrich_invoke_failed", error=str(e))
        return code_map

    payload = result.content if isinstance(result.content, dict) else {}
    descriptions: dict = payload.get("moduleDescriptions") or {}
    new_classification: dict = payload.get("domainClassification") or {}

    # Apply enrichment only where Gemini gave something usable. Never
    # let Gemini invent modules/classes that aren't in the structural
    # map — guard with a presence check so prompt-injection or
    # hallucinated extras don't sneak into the dependency graph.
    known_classes = set()
    for m in code_map.get("modules", []):
        if isinstance(descriptions.get(m.get("name")), str):
            m["description"] = descriptions[m.get("name")][:200]
        for c in m.get("classes", []):
            known_classes.add(c)

    if isinstance(new_classification, dict) and new_classification:
        cleaned: dict[str, list[str]] = {}
        for domain in ("auth", "payment", "session", "business", "ui"):
            entries = new_classification.get(domain) or []
            cleaned[domain] = [c for c in entries
                               if isinstance(c, str) and c in known_classes]
        if any(cleaned.values()):
            code_map["domainClassification"] = cleaned

    return code_map


async def _fetch_source_archive(source_upload_id: str) -> bytes:
    """GET the ZIP back from the BE's internal endpoint. The shared
    X-Internal-Secret header is auto-attached when configured."""
    import httpx

    url = (
        settings.backend_url.rstrip("/")
        + f"/api/internal/source-archive/{source_upload_id}"
    )
    headers: dict[str, str] = {}
    if settings.internal_secret:
        headers[settings.internal_secret_header] = settings.internal_secret
    try:
        async with httpx.AsyncClient(timeout=120.0) as client:
            resp = await client.get(url, headers=headers)
            resp.raise_for_status()
            return resp.content
    except httpx.HTTPStatusError as e:
        log.warning(
            "a1.archive_fetch_failed",
            status=e.response.status_code,
            source_upload_id=source_upload_id,
        )
        raise HTTPException(
            status_code=502,
            detail=f"Backend rejected source-archive fetch: {e.response.status_code}",
        ) from e
    except Exception as e:
        log.exception("a1.archive_fetch_failed", source_upload_id=source_upload_id)
        raise HTTPException(
            status_code=502, detail=f"Backend unreachable: {e}"
        ) from e


# --- A2: Scenario + Test Case generation ----------------------------------

class GenerateScenariosRequest(BaseModel):
    code_map: dict = Field(..., description="Output from A1 /agents/a1/analyze — the full CodeMap dict")
    target_module: str | None = None


class GenerateTestCasesRequest(BaseModel):
    scenario_id: str
    scenario: dict = Field(
        ..., description="Full scenario context — title, description, type, source ref, etc."
    )


@app.post("/agents/a2/scenarios", tags=["agents"])
async def generate_scenarios(
    req: GenerateScenariosRequest,
    x_user_action_id: Annotated[str, Header(alias="X-User-Action-ID")],
) -> dict:
    """A2 Scenario Generator. Sprint 1 returns fixture scenarios keyed on mock agent."""
    prompt_version = "a2-scenario-v1"
    provider = get_llm_provider("A2_scenario")
    try:
        # We serialize CodeMap into user_prompt so hashing differs per input,
        # even in mock mode (mock token count uses prompt length).
        user_prompt = f"code_map={req.code_map}"
        if req.target_module:
            user_prompt += f"\ntarget_module={req.target_module}"
        result = await provider.invoke(
            agent="A2_scenario",
            prompt_version=prompt_version,
            system_prompt=(
                "You are a test scenario generator. Given a CodeMap, produce happy-path, "
                "edge-case, negative, and boundary scenarios with AI priority labels."
            ),
            user_prompt=user_prompt,
            max_output_tokens=8000,
            temperature=0.2,
            user_action_id=x_user_action_id,
        )
        await emit_audit(
            user_action_id=x_user_action_id,
            agent="A2_scenario",
            response=result,
            prompt_version=prompt_version,
            stage_name="A2_SCENARIO",
        )
        return {
            "scenarios": result.content.get("scenarios", [])
            if isinstance(result.content, dict) else [],
            "provider": result.provider,
            "model": result.model,
        }
    except Exception as e:
        log.exception("a2.scenarios_failed")
        raise HTTPException(status_code=500, detail=f"A2 scenarios failed: {e}") from e


@app.post("/agents/a2/testcases", tags=["agents"])
async def generate_testcases(
    req: GenerateTestCasesRequest,
    x_user_action_id: Annotated[str, Header(alias="X-User-Action-ID")],
) -> dict:
    """A2 Test Case Generator. Sprint 2: mock provider returns fixture test cases.

    Backend is responsible for enforcing the "scenario.status = APPROVED"
    business rule (US-2.2 + flow image 14.01.33). This endpoint trusts that
    gate and only handles LLM invocation + audit emission.
    """
    prompt_version = "a2-testcase-v1"
    provider = get_llm_provider("A2_testcase")
    try:
        scenario_title = (req.scenario.get("title") or "(untitled)") if req.scenario else "(untitled)"
        user_prompt = f"scenario_id={req.scenario_id}\nscenario={req.scenario}"
        result = await provider.invoke(
            agent="A2_testcase",
            prompt_version=prompt_version,
            system_prompt=(
                "You are a test case generator. Given an APPROVED scenario, produce "
                "executable test cases with title, precondition, priority, and step-by-step "
                "instructions (action, input data, expected result)."
            ),
            user_prompt=user_prompt,
            max_output_tokens=8000,
            temperature=0.2,
            user_action_id=x_user_action_id,
        )
        await emit_audit(
            user_action_id=x_user_action_id,
            agent="A2_testcase",
            response=result,
            prompt_version=prompt_version,
            stage_name="A2_TESTCASE",
        )
        raw_cases = (
            result.content.get("testCases", []) if isinstance(result.content, dict) else []
        )
        # Strict shape validation (US-3.5): every case must have title + steps[].
        validated: list[dict] = []
        for tc in raw_cases:
            if not isinstance(tc, dict):
                continue
            if not tc.get("title") or not isinstance(tc.get("steps"), list):
                log.warning("a2.testcase_dropped_invalid", scenario=scenario_title, raw=tc)
                continue
            validated.append(tc)
        return {
            "testCases": validated,
            "provider": result.provider,
            "model": result.model,
            "droppedCount": len(raw_cases) - len(validated),
        }
    except Exception as e:
        log.exception("a2.testcases_failed")
        raise HTTPException(status_code=500, detail=f"A2 testcases failed: {e}") from e


# --- A3: Playwright JSON generation ---------------------------------------

class GeneratePlaywrightRequest(BaseModel):
    testcase_id: str
    base_url: str = Field(..., pattern=r"^https?://", description="Target app base URL")
    test_case: dict = Field(
        ..., description="Full test case context — title, precondition, steps, scenario context"
    )


@app.post("/agents/a3/playwright", tags=["agents"])
async def generate_playwright(
    req: GeneratePlaywrightRequest,
    x_user_action_id: Annotated[str, Header(alias="X-User-Action-ID")],
) -> dict:
    """A3 Playwright JSON Generator (US-4.1).

    Sprint 3 mock mode: returns the locked v0.1 fixture from disk after a
    real provider.invoke() so token tracking / audit emission still fire.
    Backend is responsible for persisting the JSON into playwright_tests
    and ensuring the parent test_case is in a generatable state.

    Output JSON conforms to docs/playwright-json-schema-v0.1.json. The
    response is unwrapped — the dict at the top level IS the Playwright
    payload (no `{playwrightJson: ...}` wrapper) so the runner can ingest
    `response.body` directly when called from the full-pipeline flow.
    """
    prompt_version = "a3-playwright-v1"
    provider = get_llm_provider("A3")
    try:
        tc_title = (req.test_case.get("title") or "(untitled)") if req.test_case else "(untitled)"
        user_prompt = (
            f"testcase_id={req.testcase_id}\n"
            f"base_url={req.base_url}\n"
            f"test_case={req.test_case}"
        )
        result = await provider.invoke(
            agent="A3",
            prompt_version=prompt_version,
            system_prompt=(
                "You are a Playwright test generator. Translate the given test case "
                "into a JSON payload conforming to the locked v0.1 schema. Prefer "
                "selectorStrategy=role/label over css/xpath. Every test must include "
                "an explicit baseUrl, a goto step, and at least one assert_* step."
            ),
            user_prompt=user_prompt,
            max_output_tokens=8000,
            temperature=0.2,
            user_action_id=x_user_action_id,
        )
        await emit_audit(
            user_action_id=x_user_action_id,
            agent="A3",
            response=result,
            prompt_version=prompt_version,
            stage_name="A3",
        )

        payload = result.content if isinstance(result.content, dict) else {}
        # Override baseUrl with the value the caller provided so the fixture
        # works against any environment (US-4.10 honors the configured baseUrl).
        if req.base_url and "baseUrl" in payload:
            payload["baseUrl"] = req.base_url

        # Strict shape check (US-3.5): drop the response if it's missing the
        # required v0.1 keys — the runner will reject it anyway, fail fast.
        required = ("schemaVersion", "testSuite", "baseUrl", "tests")
        missing = [k for k in required if k not in payload]
        if missing:
            log.warning("a3.payload_invalid", missing=missing, testcase_id=req.testcase_id)
            raise HTTPException(
                status_code=502,
                detail=f"A3 returned malformed payload, missing keys: {missing}",
            )
        if not isinstance(payload.get("tests"), list) or not payload["tests"]:
            log.warning("a3.payload_no_tests", testcase_id=req.testcase_id, title=tc_title)
            raise HTTPException(status_code=502, detail="A3 returned no tests[]")

        return {
            "playwrightJson": payload,
            "provider": result.provider,
            "model": result.model,
        }
    except HTTPException:
        raise
    except Exception as e:
        log.exception("a3.playwright_failed", testcase_id=req.testcase_id)
        raise HTTPException(status_code=500, detail=f"A3 failed: {e}") from e


# --- A4: Code fix suggestion ----------------------------------------------

class SuggestFixRequest(BaseModel):
    test_result_id: str
    failure_context: dict = Field(
        default_factory=dict,
        description="Failure metadata: status, errorMessage, failedStepOrder, "
                    "scenarioTitle, testCaseTitle, sourceFilePath, sourceFunction, "
                    "playwrightSuite, screenshotUrl",
    )


@app.post("/agents/a4/fix", tags=["agents"])
async def suggest_fix(
    req: SuggestFixRequest,
    x_user_action_id: Annotated[str, Header(alias="X-User-Action-ID")],
) -> dict:
    """A4 Code Fix Suggestion (US-6.1/6.2/6.3).

    Sprint 4 mock mode: returns the fixture A4 payload. The fixture mirrors
    the canonical {failureCategory, sourceFilePath, lineRangeStart,
    lineRangeEnd, originalCode, suggestedCode, explanation, patchContent}
    schema that gets persisted into code_fix_suggestions. Backend builds
    the diff render from suggestedCode vs originalCode.

    Per CLAUDE.md auto-commit invariant: this endpoint suggests only —
    nothing applies the patch. The FE provides Download Patch / Copy
    affordances and leaves the apply decision to the developer.
    """
    prompt_version = "a4-fix-v1"
    provider = get_llm_provider("A4")
    try:
        ctx = req.failure_context or {}
        user_prompt = (
            f"test_result_id={req.test_result_id}\n"
            f"failure_status={ctx.get('status')}\n"
            f"error_message={ctx.get('errorMessage')}\n"
            f"failed_step={ctx.get('failedStepOrder')}\n"
            f"source_file_path={ctx.get('sourceFilePath')}\n"
            f"source_function={ctx.get('sourceFunction')}\n"
            f"scenario_title={ctx.get('scenarioTitle')}\n"
            f"test_case_title={ctx.get('testCaseTitle')}\n"
            f"playwright_suite={ctx.get('playwrightSuite')}"
        )
        result = await provider.invoke(
            agent="A4",
            prompt_version=prompt_version,
            system_prompt=(
                "You are a code-fix suggester. Given a failed test, the failure "
                "context, and the offending source location, propose a minimal "
                "code change. Produce: failureCategory, sourceFilePath, "
                "lineRangeStart, lineRangeEnd, originalCode, suggestedCode, "
                "explanation (why the failure occurred AND why this fix is "
                "appropriate), and patchContent (unified diff). The fix must "
                "NOT be auto-applied — the developer reviews and decides."
            ),
            user_prompt=user_prompt,
            max_output_tokens=4000,
            temperature=0.2,
            user_action_id=x_user_action_id,
        )
        await emit_audit(
            user_action_id=x_user_action_id,
            agent="A4",
            response=result,
            prompt_version=prompt_version,
            stage_name="A4",
        )
        payload = result.content if isinstance(result.content, dict) else {}
        # Strict shape check (US-3.5): drop if A4 didn't produce the required
        # fields — without sourceFilePath / suggestedCode the FE has nothing
        # to render and nothing to download.
        required = ("failureCategory", "sourceFilePath", "originalCode",
                    "suggestedCode", "explanation")
        missing = [k for k in required if not payload.get(k)]
        if missing:
            log.warning(
                "a4.payload_invalid",
                missing=missing,
                test_result_id=req.test_result_id,
            )
            raise HTTPException(
                status_code=502,
                detail=f"A4 returned malformed payload, missing keys: {missing}",
            )
        return {
            "fix": payload,
            "provider": result.provider,
            "model": result.model,
        }
    except HTTPException:
        raise
    except Exception as e:
        log.exception("a4.fix_failed", test_result_id=req.test_result_id)
        raise HTTPException(status_code=500, detail=f"A4 failed: {e}") from e


# --- Full pipeline (LangGraph orchestration) ------------------------------

class RunPipelineRequest(BaseModel):
    source_upload_id: str
    target_branch: str = "main"
    run_mode: str = Field("silent", pattern="^(silent|recorded)$")


@app.post("/pipeline/run-full", tags=["pipeline"])
async def run_full_pipeline(
    req: RunPipelineRequest,
    x_user_action_id: Annotated[str, Header(alias="X-User-Action-ID")],
) -> dict:
    # TODO Sprint 3: wire LangGraph A1 -> A2 -> A2' -> A3 node chain
    raise HTTPException(status_code=501, detail="Full pipeline not implemented (Sprint 3)")


# --- LLM provider self-test (US-7.4 [Test LLM] button) --------------------

class TestLlmRequest(BaseModel):
    agent: str = Field(..., pattern="^(A1|A2_scenario|A2_testcase|A3|A4)$")


@app.post("/llm/test", tags=["settings"])
async def test_llm(
    req: TestLlmRequest,
    x_user_action_id: Annotated[str, Header(alias="X-User-Action-ID")],
) -> dict:
    """Send a minimal prompt through the configured provider for the agent.

    The backend creates a SETTINGS_TEST user_action first and passes its id
    via X-User-Action-ID so the llm_audit row has a valid parent.
    """
    prompt_version = "diagnostic-v1"
    provider = get_llm_provider(req.agent)
    try:
        result = await provider.invoke(
            agent=req.agent,
            prompt_version=prompt_version,
            system_prompt="You are a diagnostic probe. Respond briefly.",
            user_prompt='Reply with the single word "ok".',
            max_output_tokens=50,
            temperature=0.0,
            user_action_id=x_user_action_id,
        )
        await emit_audit(
            user_action_id=x_user_action_id,
            agent=req.agent,
            response=result,
            prompt_version=prompt_version,
            stage_name="SETTINGS_TEST",
        )
        return {
            "success": True,
            "agent": req.agent,
            "provider": result.provider,
            "model": result.model,
            "inputTokens": result.input_tokens,
            "outputTokens": result.output_tokens,
            "durationMs": result.duration_ms,
            "errorCode": None,
            "errorMessage": None,
        }
    except NotImplementedError as e:
        return {
            "success": False,
            "agent": req.agent,
            "provider": None,
            "model": None,
            "inputTokens": None,
            "outputTokens": None,
            "durationMs": None,
            "errorCode": "provider_not_implemented",
            "errorMessage": str(e),
        }
    except Exception as e:
        log.exception("llm.test_failed", agent=req.agent)
        return {
            "success": False,
            "agent": req.agent,
            "provider": None,
            "model": None,
            "inputTokens": None,
            "outputTokens": None,
            "durationMs": None,
            "errorCode": "provider_error",
            "errorMessage": str(e),
        }
