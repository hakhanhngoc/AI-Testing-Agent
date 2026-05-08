package com.fpt.nova.usage;

import com.fpt.nova.usage.model.ActionStatus;
import com.fpt.nova.usage.model.ActionType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Repository
public interface UserActionRepository extends JpaRepository<UserAction, UUID> {

    Page<UserAction> findByUserIdOrderByStartedAtDesc(UUID userId, Pageable pageable);

    @Query("""
           SELECT COUNT(ua)
             FROM UserAction ua
            WHERE ua.userId   = :userId
              AND ua.startedAt >= :from
              AND ua.startedAt <  :to
              AND ua.status   = :status
           """)
    long countInRange(@Param("userId") UUID userId,
                      @Param("from") OffsetDateTime from,
                      @Param("to")   OffsetDateTime to,
                      @Param("status") ActionStatus status);

    /**
     * Aggregated totals in a single round trip. Returns a single row of Object[]:
     * { count, tokensIn, tokensOut, tokensCached, costUsd, costSavedUsd }.
     * Columns are NULL-safe (COALESCE) when the table has no matching rows.
     */
    @Query("""
           SELECT COUNT(ua),
                  COALESCE(SUM(ua.tokensInput),   0),
                  COALESCE(SUM(ua.tokensOutput),  0),
                  COALESCE(SUM(ua.tokensCached),  0),
                  COALESCE(SUM(ua.costUsd),       0),
                  COALESCE(SUM(ua.costSavedUsd),  0)
             FROM UserAction ua
            WHERE ua.userId   = :userId
              AND ua.startedAt >= :from
              AND ua.startedAt <  :to
           """)
    Object[] aggregateInRange(@Param("userId") UUID userId,
                              @Param("from") OffsetDateTime from,
                              @Param("to")   OffsetDateTime to);

    /** Per action type breakdown. */
    @Query("""
           SELECT ua.actionType,
                  COUNT(ua),
                  COALESCE(SUM(ua.tokensInput),  0),
                  COALESCE(SUM(ua.tokensOutput), 0),
                  COALESCE(SUM(ua.costUsd),      0)
             FROM UserAction ua
            WHERE ua.userId    = :userId
              AND ua.startedAt >= :from
              AND ua.startedAt <  :to
         GROUP BY ua.actionType
         ORDER BY SUM(ua.costUsd) DESC
           """)
    List<Object[]> breakdownByAction(@Param("userId") UUID userId,
                                     @Param("from") OffsetDateTime from,
                                     @Param("to")   OffsetDateTime to);
}
