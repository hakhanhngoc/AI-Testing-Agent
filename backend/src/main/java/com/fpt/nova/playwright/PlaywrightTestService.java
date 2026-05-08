package com.fpt.nova.playwright;

import com.fpt.nova.common.exception.ApiException;
import com.fpt.nova.common.web.PagedResponse;
import com.fpt.nova.playwright.dto.PlaywrightTestDetail;
import com.fpt.nova.playwright.dto.PlaywrightTestSummary;
import com.fpt.nova.playwright.dto.PlaywrightUpdateRequest;
import com.fpt.nova.playwright.model.PlaywrightTestStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.UUID;

import static com.fpt.nova.playwright.PlaywrightTestSpecifications.*;

@Service
@RequiredArgsConstructor
public class PlaywrightTestService {

    private static final int MAX_PAGE_SIZE = 100;

    private final PlaywrightTestRepository repository;

    @Transactional(readOnly = true)
    public PagedResponse<PlaywrightTestSummary> list(
            UUID testCaseId,
            UUID scenarioId,
            Collection<PlaywrightTestStatus> statuses,
            int page,
            int size
    ) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), MAX_PAGE_SIZE);

        var spec = allOf(
                testCaseId(testCaseId),
                scenarioId(scenarioId),
                statusIn(statuses)
        );
        var pageable = PageRequest.of(safePage, safeSize,
                Sort.by(Sort.Direction.DESC, "updatedAt"));
        var result = repository.findAll(spec, pageable);
        return PagedResponse.from(result, PlaywrightTestSummary::from);
    }

    @Transactional(readOnly = true)
    public PlaywrightTestDetail findById(UUID id) {
        return PlaywrightTestDetail.from(load(id));
    }

    /**
     * Update the JSON payload (US-4.3). Validates against the v0.1 schema
     * before persisting and bumps {@code version}. On a successful save the
     * status flips GENERATED -> VALIDATED so the dispatcher knows the
     * payload is editor-approved.
     */
    @Transactional
    public PlaywrightTestDetail update(UUID id, PlaywrightUpdateRequest patch) {
        var pw = load(id);

        if (patch.jsonContent() != null) {
            PlaywrightSchemaValidator.validate(patch.jsonContent());
            pw.setJsonContent(patch.jsonContent());
            pw.setVersion(pw.getVersion() + 1);
            // Editor save = "I confirm this is good". Promote unless the user
            // explicitly asked for a different status.
            if (patch.status() == null && pw.getStatus() == PlaywrightTestStatus.GENERATED) {
                pw.setStatus(PlaywrightTestStatus.VALIDATED);
            }
            // Pre-rendered .spec.ts is invalid after a JSON edit — wipe it so
            // the runner re-transpiles on the next dispatch.
            pw.setScriptContent(null);
        }
        if (patch.status() != null) {
            pw.setStatus(patch.status());
        }
        repository.save(pw);
        return PlaywrightTestDetail.from(pw);
    }

    private PlaywrightTest load(UUID id) {
        return repository.findById(id).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "playwright_test_not_found",
                        "Playwright test not found: " + id));
    }
}
