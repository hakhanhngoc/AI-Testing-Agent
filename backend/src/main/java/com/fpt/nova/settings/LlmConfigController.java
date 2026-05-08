package com.fpt.nova.settings;

import com.fpt.nova.common.exception.ApiException;
import com.fpt.nova.common.httpclient.AiAgentsClient;
import com.fpt.nova.common.security.UserPrincipal;
import com.fpt.nova.settings.dto.LlmConfig;
import com.fpt.nova.settings.dto.TestLlmRequest;
import com.fpt.nova.settings.dto.TestLlmResponse;
import com.fpt.nova.usage.ActionTrackingService;
import com.fpt.nova.usage.model.ActionType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/settings/llm")
@RequiredArgsConstructor
public class LlmConfigController {

    private final LlmConfigService service;
    private final AiAgentsClient aiAgentsClient;
    private final ActionTrackingService tracking;

    @GetMapping
    public LlmConfig current() {
        return service.load();
    }

    @PatchMapping
    @PreAuthorize("hasAnyRole('QA_LEAD', 'ADMIN')")
    public LlmConfig update(
            @Valid @RequestBody LlmConfig payload,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        if (principal == null) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "unauthenticated", "Not authenticated");
        }
        return service.update(payload, principal.userId());
    }

    @PostMapping("/test")
    @PreAuthorize("hasAnyRole('QA_LEAD', 'ADMIN')")
    public TestLlmResponse test(
            @Valid @RequestBody TestLlmRequest req,
            @AuthenticationPrincipal UserPrincipal principal,
            HttpServletRequest request
    ) {
        if (principal == null) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "unauthenticated", "Not authenticated");
        }
        // Ensure the config knows this agent before we spend any budget
        service.agentConfig(req.agent());

        // §9.3 invariant: every LLM call must be attributable. Create the
        // user_action FIRST so Python's audit POST won't fail FK checks.
        UUID actionId = tracking.startAction(
                principal.userId(),
                ActionType.SETTINGS_TEST,
                "llm_agent",
                null,
                request.getRemoteAddr(),
                request.getHeader("User-Agent")
        );

        try {
            TestLlmResponse response = aiAgentsClient.testLlm(req.agent(), actionId);
            if (response.success()) {
                tracking.complete(actionId);
            } else {
                tracking.fail(actionId, response.errorMessage());
            }
            return response;
        } catch (RuntimeException e) {
            tracking.fail(actionId, e.getMessage());
            throw e;
        }
    }
}
