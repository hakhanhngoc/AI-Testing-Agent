package com.fpt.nova.scenario.dto;

import java.util.List;
import java.util.UUID;

/** Response of POST /api/scenarios/generate — end of the A1→A2 mock pipeline. */
public record ScenarioGenerateResponse(
        UUID userActionId,
        int scenariosCreated,
        CodeMapSummary codeMap,
        List<ScenarioSummary> scenarios
) {

    /** Compact snapshot of the A1 output so the UI can show "N modules, M endpoints". */
    public record CodeMapSummary(
            int moduleCount,
            int endpointCount,
            int componentCount,
            boolean mock
    ) {}
}
