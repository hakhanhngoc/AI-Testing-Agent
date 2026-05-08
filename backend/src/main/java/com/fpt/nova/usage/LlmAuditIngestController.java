package com.fpt.nova.usage;

import com.fpt.nova.usage.dto.LlmAuditIngestRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

/**
 * Internal ingestion endpoint: the Python ai-agents service POSTs one
 * {@link LlmAuditIngestRequest} per completed provider invocation. This
 * endpoint is unauthenticated (permitAll in SecurityConfig) because the
 * ai-agents container has no user JWT — access control is by network
 * (docker-compose internal network) and by the secret header that will
 * be added in Sprint 4 hardening.
 *
 * TODO Sprint 4: add X-Internal-Secret header check before UAT.
 */
@Slf4j
@RestController
@RequestMapping("/api/internal")
@RequiredArgsConstructor
public class LlmAuditIngestController {

    private final ActionTrackingService tracking;
    private final LlmAuditEncryption encryption;

    @PostMapping("/llm-audit")
    public Map<String, Object> ingest(@Valid @RequestBody LlmAuditIngestRequest req) {
        var audit = LlmAudit.builder()
                .userActionId(req.userActionId())
                .pipelineRunId(req.pipelineRunId())
                .stageName(req.stageName())
                .agentName(req.agentName())
                .provider(req.provider())
                .model(req.model())
                .promptVersion(req.promptVersion())
                .inputTokens(req.inputTokens())
                .outputTokens(req.outputTokens())
                .cachedTokens(req.cachedTokens())
                .cachedHit(req.cachedHit())
                .costUsd(req.costUsd() == null ? BigDecimal.ZERO : req.costUsd())
                .durationMs(req.durationMs())
                .errorCode(req.errorCode())
                .userPromptSample(encryption.encrypt(req.userPromptSample()))
                .build();
        UUID id = tracking.recordLlmCall(audit);
        log.debug("llm_audit.ingested id={} userAction={} tokens={}+{}",
                id, req.userActionId(), req.inputTokens(), req.outputTokens());
        return Map.of("id", id);
    }
}
