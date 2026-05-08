package com.fpt.nova.fix;

import com.fpt.nova.common.exception.ApiException;
import com.fpt.nova.fix.dto.CodeFixDecisionRequest;
import com.fpt.nova.fix.dto.CodeFixDetail;
import com.fpt.nova.fix.dto.CodeFixSummary;
import com.fpt.nova.fix.model.CodeFixStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class CodeFixService {

    private final CodeFixSuggestionRepository repository;

    @Transactional(readOnly = true)
    public CodeFixDetail findById(UUID id) {
        return CodeFixDetail.from(load(id));
    }

    /** Returns the latest suggestion for a test result (used by ResultDetailPage poll). */
    @Transactional(readOnly = true)
    public Optional<CodeFixDetail> findLatestForTestResult(UUID testResultId) {
        return repository.findFirstByTestResultIdOrderByCreatedAtDesc(testResultId)
                .map(CodeFixDetail::from);
    }

    @Transactional(readOnly = true)
    public List<CodeFixSummary> findByExecutionId(UUID executionId) {
        return repository.findByTestResultExecutionIdOrderByCreatedAtAsc(executionId)
                .stream().map(CodeFixSummary::from).toList();
    }

    /**
     * Mark a suggestion ACCEPTED (developer manually applied) or REJECTED.
     * Per the auto-commit invariant we never write to source — this just
     * records the human decision so the same suggestion isn't surfaced
     * again on the next page reload.
     */
    @Transactional
    public CodeFixDetail decide(UUID id, CodeFixDecisionRequest req, UUID decidedBy) {
        if (req.status() != CodeFixStatus.ACCEPTED && req.status() != CodeFixStatus.REJECTED) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_decision",
                    "status must be ACCEPTED or REJECTED");
        }
        if (req.status() == CodeFixStatus.REJECTED
                && (req.rejectedReason() == null || req.rejectedReason().isBlank())) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "rejected_reason_required",
                    "REJECTED decisions must include a reason");
        }

        var suggestion = load(id);
        if (suggestion.getStatus() != CodeFixStatus.SUGGESTED) {
            throw new ApiException(HttpStatus.CONFLICT, "already_decided",
                    "Suggestion already " + suggestion.getStatus() + "; create a new one to retry");
        }
        suggestion.setStatus(req.status());
        suggestion.setRejectedReason(req.status() == CodeFixStatus.REJECTED
                ? req.rejectedReason() : null);
        suggestion.setDecidedBy(decidedBy);
        suggestion.setDecidedAt(OffsetDateTime.now());
        repository.save(suggestion);
        return CodeFixDetail.from(suggestion);
    }

    private CodeFixSuggestion load(UUID id) {
        return repository.findById(id).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "code_fix_not_found",
                        "Code fix suggestion not found: " + id));
    }
}
