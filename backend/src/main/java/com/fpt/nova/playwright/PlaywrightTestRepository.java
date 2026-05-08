package com.fpt.nova.playwright;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface PlaywrightTestRepository
        extends JpaRepository<PlaywrightTest, UUID>,
                JpaSpecificationExecutor<PlaywrightTest> {

    /** Eager-fetch parent test case + scenario only on list paths. */
    @Override
    @EntityGraph(attributePaths = {"testCase", "testCase.scenario"})
    Page<PlaywrightTest> findAll(@Nullable Specification<PlaywrightTest> spec, Pageable pageable);

    /**
     * Most recent payload for a given test case. We allow multiple rows
     * (versioned regenerations) but the UI generally wants the freshest one.
     */
    @EntityGraph(attributePaths = {"testCase", "testCase.scenario"})
    List<PlaywrightTest> findByTestCaseIdOrderByCreatedAtDesc(UUID testCaseId);
}
