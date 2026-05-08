package com.fpt.nova.execution;

import com.fpt.nova.execution.model.ExecutionStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.List;

import java.util.UUID;

@Repository
public interface TestExecutionRepository
        extends JpaRepository<TestExecution, UUID>,
                JpaSpecificationExecutor<TestExecution> {

    @Override
    @EntityGraph(attributePaths = {"playwrightTest", "playwrightTest.testCase",
                                   "playwrightTest.testCase.scenario"})
    Page<TestExecution> findAll(@Nullable Specification<TestExecution> spec, Pageable pageable);

    /** Recent failures for the dashboard (US-5.2). */
    @EntityGraph(attributePaths = {"playwrightTest", "playwrightTest.testCase",
                                   "playwrightTest.testCase.scenario"})
    List<TestExecution> findTop20ByStatusOrderByCreatedAtDesc(ExecutionStatus status);

    @Query("SELECT COUNT(e) FROM TestExecution e WHERE e.status = :status AND e.createdAt >= :since")
    long countByStatusSince(ExecutionStatus status, OffsetDateTime since);

    @Query("SELECT AVG(e.durationMs) FROM TestExecution e WHERE e.status IN " +
           "(com.fpt.nova.execution.model.ExecutionStatus.PASSED, com.fpt.nova.execution.model.ExecutionStatus.FAILED) " +
           "AND e.createdAt >= :since")
    Double avgDurationSince(OffsetDateTime since);

    @Query("SELECT COUNT(e) FROM TestExecution e WHERE e.createdAt >= :since")
    long countAllSince(OffsetDateTime since);
}
