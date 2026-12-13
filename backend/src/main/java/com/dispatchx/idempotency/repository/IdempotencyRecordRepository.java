package com.dispatchx.idempotency.repository;

import com.dispatchx.idempotency.entity.IdempotencyRecord;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface IdempotencyRecordRepository extends JpaRepository<IdempotencyRecord, Long> {
    Optional<IdempotencyRecord> findByCustomerIdAndEndpointAndIdempotencyKey(
            Long customerId, String endpoint, String idempotencyKey);
}
