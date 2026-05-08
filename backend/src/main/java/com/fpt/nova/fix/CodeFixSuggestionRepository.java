package com.fpt.nova.fix;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface CodeFixSuggestionRepository extends JpaRepository<CodeFixSuggestion, UUID> {

    /** Most recent suggestion for a result, eager-fetching the parent for the detail card. */
    @EntityGraph(attributePaths = {"testResult"})
    Optional<CodeFixSuggestion> findFirstByTestResultIdOrderByCreatedAtDesc(UUID testResultId);

    /** All suggestions for an execution, in creation order, for the drill-down view. */
    @EntityGraph(attributePaths = {"testResult"})
    List<CodeFixSuggestion> findByTestResultExecutionIdOrderByCreatedAtAsc(UUID executionId);

    @EntityGraph(attributePaths = {"testResult"})
    List<CodeFixSuggestion> findByTestResultIdOrderByCreatedAtAsc(UUID testResultId);
}
