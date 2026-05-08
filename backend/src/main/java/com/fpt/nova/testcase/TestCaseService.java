package com.fpt.nova.testcase;

import com.fpt.nova.common.exception.ApiException;
import com.fpt.nova.common.web.PagedResponse;
import com.fpt.nova.scenario.model.GeneratedBy;
import com.fpt.nova.testcase.dto.TestCaseSummary;
import com.fpt.nova.testcase.dto.TestCaseUpdateRequest;
import com.fpt.nova.testcase.model.TestCasePriority;
import com.fpt.nova.testcase.model.TestCaseStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.UUID;

import static com.fpt.nova.testcase.TestCaseSpecifications.*;

@Service
@RequiredArgsConstructor
public class TestCaseService {

    private static final int MAX_PAGE_SIZE = 100;

    private final TestCaseRepository repository;

    @Transactional(readOnly = true)
    public PagedResponse<TestCaseSummary> list(
            UUID scenarioId,
            Collection<TestCaseStatus> statuses,
            Collection<TestCasePriority> priorities,
            GeneratedBy generatedBy,
            String search,
            int page,
            int size
    ) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), MAX_PAGE_SIZE);

        var spec = allOf(
                scenarioId(scenarioId),
                statusIn(statuses),
                priorityIn(priorities),
                generatedBy(generatedBy),
                titleContains(search)
        );

        // Group-by-scenario view per AC: sort scenarioId first (so rows of the
        // same scenario cluster together), then most-recent updates at the top.
        var pageable = PageRequest.of(safePage, safeSize,
                Sort.by(Sort.Order.asc("scenario.id"),
                        Sort.Order.desc("updatedAt")));

        var result = repository.findAll(spec, pageable);
        return PagedResponse.from(result, TestCaseSummary::from);
    }

    @Transactional(readOnly = true)
    public TestCaseSummary findById(UUID id) {
        return TestCaseSummary.from(load(id));
    }

    /** Partial update (US-2.4). Null fields untouched. */
    @Transactional
    public TestCaseSummary update(UUID id, TestCaseUpdateRequest patch) {
        var tc = load(id);
        if (patch.title() != null)        tc.setTitle(patch.title());
        if (patch.precondition() != null) tc.setPrecondition(patch.precondition());
        if (patch.priority() != null)     tc.setPriority(patch.priority());
        if (patch.status() != null)       tc.setStatus(patch.status());
        repository.save(tc);
        return TestCaseSummary.from(tc);
    }

    private TestCase load(UUID id) {
        return repository.findById(id).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "test_case_not_found",
                        "Test case not found: " + id));
    }
}
