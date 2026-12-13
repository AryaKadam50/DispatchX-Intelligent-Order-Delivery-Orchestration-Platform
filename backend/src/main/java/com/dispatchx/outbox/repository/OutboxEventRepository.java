package com.dispatchx.outbox.repository;

import com.dispatchx.outbox.entity.OutboxEvent;
import com.dispatchx.outbox.entity.OutboxStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;

public interface OutboxEventRepository extends JpaRepository<OutboxEvent, Long> {

    @Query("""
            SELECT o FROM OutboxEvent o
            WHERE o.status IN ('PENDING', 'FAILED')
              AND o.nextAttemptAt <= :now
            ORDER BY o.id ASC
            """)
    List<OutboxEvent> findDueEvents(@Param("now") Instant now, Pageable pageable);

    Page<OutboxEvent> findAllByOrderByCreatedAtDesc(Pageable pageable);

    Page<OutboxEvent> findByStatusOrderByCreatedAtDesc(OutboxStatus status, Pageable pageable);

    List<OutboxEvent> findByAggregateTypeAndAggregateIdOrderByIdAsc(String aggregateType, String aggregateId);

    long countByStatus(OutboxStatus status);
}
