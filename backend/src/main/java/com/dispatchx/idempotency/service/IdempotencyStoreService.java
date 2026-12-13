package com.dispatchx.idempotency.service;

import com.dispatchx.idempotency.entity.IdempotencyRecord;
import com.dispatchx.idempotency.entity.IdempotencyStatus;
import com.dispatchx.idempotency.repository.IdempotencyRecordRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@Service
public class IdempotencyStoreService {

    private final IdempotencyRecordRepository repository;

    public IdempotencyStoreService(IdempotencyRecordRepository repository) {
        this.repository = repository;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void createInProgress(Long customerId, String endpoint, String key, String requestHash) {
        repository.saveAndFlush(new IdempotencyRecord(customerId, endpoint, key, requestHash));
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public Optional<IdempotencyRecord> findExisting(Long customerId, String endpoint, String key) {
        return repository.findByCustomerIdAndEndpointAndIdempotencyKey(customerId, endpoint, key);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markCompleted(
            Long customerId,
            String endpoint,
            String key,
            int responseStatus,
            String responseBody,
            Long orderId
    ) {
        IdempotencyRecord record = repository.findByCustomerIdAndEndpointAndIdempotencyKey(customerId, endpoint, key)
                .orElseThrow();
        record.setStatus(IdempotencyStatus.COMPLETED);
        record.setResponseStatus(responseStatus);
        record.setResponseBody(responseBody);
        record.setOrderId(orderId);
        repository.save(record);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markFailed(
            Long customerId,
            String endpoint,
            String key,
            int responseStatus,
            String errorMessage
    ) {
        repository.findByCustomerIdAndEndpointAndIdempotencyKey(customerId, endpoint, key)
                .ifPresent(record -> {
                    record.setStatus(IdempotencyStatus.FAILED);
                    record.setResponseStatus(responseStatus);
                    record.setResponseBody(errorMessage);
                    repository.save(record);
                });
    }
}
