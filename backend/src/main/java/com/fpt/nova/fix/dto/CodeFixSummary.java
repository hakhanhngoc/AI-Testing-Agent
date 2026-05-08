package com.fpt.nova.fix.dto;

import com.fpt.nova.fix.CodeFixSuggestion;
import com.fpt.nova.fix.model.CodeFixStatus;
import com.fpt.nova.fix.model.FailureCategory;

import java.time.OffsetDateTime;
import java.util.UUID;

/** Lightweight row used by lists; no original/suggested code so payload is small. */
public record CodeFixSummary(
        UUID id,
        UUID testResultId,
        String sourceFilePath,
        Integer lineRangeStart,
        Integer lineRangeEnd,
        FailureCategory failureCategory,
        CodeFixStatus status,
        OffsetDateTime createdAt
) {
    public static CodeFixSummary from(CodeFixSuggestion s) {
        return new CodeFixSummary(
                s.getId(),
                s.getTestResult() != null ? s.getTestResult().getId() : null,
                s.getSourceFilePath(),
                s.getLineRangeStart(),
                s.getLineRangeEnd(),
                s.getFailureCategory(),
                s.getStatus(),
                s.getCreatedAt()
        );
    }
}
