package com.fpt.nova.usage;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface LlmAuditRepository extends JpaRepository<LlmAudit, UUID> {

    List<LlmAudit> findByUserActionIdOrderByCreatedAtAsc(UUID userActionId);
}
