package com.fpt.nova.scenario;

import com.fpt.nova.common.exception.ApiException;
import com.fpt.nova.common.security.UserPrincipal;
import com.fpt.nova.common.web.PagedResponse;
import com.fpt.nova.scenario.dto.ScenarioDetail;
import com.fpt.nova.scenario.dto.ScenarioGenerateRequest;
import com.fpt.nova.scenario.dto.ScenarioGenerateResponse;
import com.fpt.nova.scenario.dto.ScenarioSummary;
import com.fpt.nova.scenario.dto.ScenarioUpdateRequest;
import com.fpt.nova.scenario.model.GeneratedBy;
import com.fpt.nova.scenario.model.ScenarioStatus;
import com.fpt.nova.scenario.model.ScenarioType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/scenarios")
@RequiredArgsConstructor
public class TestScenarioController {

    private final TestScenarioService service;
    private final ScenarioGenerationService generationService;

    @GetMapping
    public PagedResponse<ScenarioSummary> list(
            @RequestParam(required = false) String module,
            @RequestParam(required = false) List<ScenarioStatus> status,
            @RequestParam(required = false) List<ScenarioType> type,
            @RequestParam(required = false) GeneratedBy generatedBy,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return service.list(module, status, type, generatedBy, search, page, size);
    }

    @GetMapping("/{id}")
    public ScenarioDetail get(@PathVariable UUID id) {
        return service.findById(id);
    }

    @PatchMapping("/{id}")
    public ScenarioDetail update(
            @PathVariable UUID id,
            @Valid @RequestBody ScenarioUpdateRequest patch
    ) {
        return service.update(id, patch);
    }

    /** A1→A2 mock pipeline (Sprint 1 prototype). */
    @PostMapping("/generate")
    public ScenarioGenerateResponse generate(
            @Valid @RequestBody ScenarioGenerateRequest req,
            @AuthenticationPrincipal UserPrincipal principal,
            HttpServletRequest request
    ) {
        if (principal == null) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "unauthenticated", "Not authenticated");
        }
        return generationService.generate(
                req.sourceUploadId(),
                req.targetModule(),
                principal.userId(),
                request.getRemoteAddr(),
                request.getHeader("User-Agent")
        );
    }
}
