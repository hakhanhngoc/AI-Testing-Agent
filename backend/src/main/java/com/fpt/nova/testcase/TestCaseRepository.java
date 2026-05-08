package com.fpt.nova.testcase;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Repository;

import java.util.UUID;

@Repository
public interface TestCaseRepository
        extends JpaRepository<TestCase, UUID>,
                JpaSpecificationExecutor<TestCase> {

    /**
     * Override the default list method so the eager-fetch via EntityGraph
     * runs only when we actually need the joined scenario (list pages).
     * Point-reads via {@code findById} still use the lazy default, keeping
     * single-row updates cheap.
     */
    @Override
    @EntityGraph(attributePaths = {"scenario"})
    Page<TestCase> findAll(@Nullable Specification<TestCase> spec, Pageable pageable);
}
