package com.fpt.nova.execution;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface TestResultRepository extends JpaRepository<TestResult, UUID> {

    @EntityGraph(attributePaths = {"testCase"})
    List<TestResult> findByExecutionIdOrderByCreatedAtAsc(UUID executionId);
}
