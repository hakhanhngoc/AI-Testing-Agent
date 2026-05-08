package com.fpt.nova.fix.dto;

import com.fpt.nova.fix.CodeFixSuggestion;
import com.fpt.nova.fix.model.CodeFixStatus;
import com.fpt.nova.fix.model.FailureCategory;

import java.time.OffsetDateTime;
import java.util.UUID;

/** Full suggestion incl. originalCode + suggestedCode + patch (US-6.2 / US-6.3). */
public record CodeFixDetail(
        UUID id,
        UUID testResultId,
        String sourceFilePath,
        Integer lineRangeStart,
        Integer lineRangeEnd,
        FailureCategory failureCategory,
        String originalCode,
        String suggestedCode,
        String explanation,
        String patchContent,
        CodeFixStatus status,
        String rejectedReason,
        UUID decidedBy,
        OffsetDateTime decidedAt,
        OffsetDateTime createdAt
) {
    public static CodeFixDetail from(CodeFixSuggestion s) {
        return new CodeFixDetail(
                s.getId(),
                s.getTestResult() != null ? s.getTestResult().getId() : null,
                s.getSourceFilePath(),
                s.getLineRangeStart(),
                s.getLineRangeEnd(),
                s.getFailureCategory(),
                s.getOriginalCode(),
                s.getSuggestedCode(),
                s.getExplanation(),
                s.getPatchContent(),
                s.getStatus(),
                s.getRejectedReason(),
                s.getDecidedBy(),
                s.getDecidedAt(),
                s.getCreatedAt()
        );
    }
}
