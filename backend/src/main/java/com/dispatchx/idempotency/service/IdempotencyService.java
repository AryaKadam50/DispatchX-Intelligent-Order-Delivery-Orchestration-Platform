package com.dispatchx.idempotency.service;

import com.dispatchx.common.exception.ApiException;
import com.dispatchx.common.exception.DuplicateResourceException;
import com.dispatchx.common.observability.DispatchXMetrics;
import com.dispatchx.idempotency.entity.IdempotencyRecord;
import com.dispatchx.idempotency.entity.IdempotencyStatus;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.function.Function;
import java.util.function.Supplier;

@Service
public class IdempotencyService {

    public record IdempotentExecutionResult<T>(T result, boolean replayed) {
    }

    private final IdempotencyStoreService storeService;
    private final ObjectMapper objectMapper;
    private final DispatchXMetrics metrics;

    public IdempotencyService(IdempotencyStoreService storeService, ObjectMapper objectMapper) {
        this(storeService, objectMapper, DispatchXMetrics.noop());
    }

    @Autowired
    public IdempotencyService(
            IdempotencyStoreService storeService,
            ObjectMapper objectMapper,
            DispatchXMetrics metrics
    ) {
        this.storeService = storeService;
        this.objectMapper = objectMapper;
        this.metrics = metrics;
    }

    public <T> IdempotentExecutionResult<T> execute(
            Long customerId,
            String endpoint,
            String idempotencyKey,
            Object requestPayload,
            Class<T> responseType,
            Function<T, Long> orderIdExtractor,
            Supplier<T> action
    ) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            return new IdempotentExecutionResult<>(action.get(), false);
        }

        String normalizedKey = idempotencyKey.trim();
        String requestHash = computeFingerprint(requestPayload);

        try {
            storeService.createInProgress(customerId, endpoint, normalizedKey, requestHash);
        } catch (DataIntegrityViolationException ex) {
            return new IdempotentExecutionResult<>(
                    handleExistingKey(customerId, endpoint, normalizedKey, requestHash, responseType),
                    true
            );
        }

        try {
            T result = action.get();
            String body = serialize(result);
            Long orderId = orderIdExtractor != null ? orderIdExtractor.apply(result) : null;
            storeService.markCompleted(customerId, endpoint, normalizedKey, HttpStatus.CREATED.value(), body, orderId);
            metrics.recordIdempotencyOutcome("created");
            return new IdempotentExecutionResult<>(result, false);
        } catch (ApiException ex) {
            storeService.markFailed(customerId, endpoint, normalizedKey, ex.getStatus().value(), ex.getMessage());
            throw ex;
        } catch (RuntimeException ex) {
            storeService.markFailed(customerId, endpoint, normalizedKey, HttpStatus.INTERNAL_SERVER_ERROR.value(), ex.getMessage());
            throw ex;
        }
    }

    private <T> T handleExistingKey(
            Long customerId,
            String endpoint,
            String key,
            String requestHash,
            Class<T> responseType
    ) {
        IdempotencyRecord record = awaitCompletion(customerId, endpoint, key);

        if (!record.getRequestHash().equals(requestHash)) {
            metrics.recordIdempotencyOutcome("conflict");
            throw new DuplicateResourceException(
                    "Idempotency-Key '" + key + "' was already used with a different request payload");
        }

        if (record.getStatus() == IdempotencyStatus.IN_PROGRESS) {
            metrics.recordIdempotencyOutcome("in_progress_conflict");
            throw new DuplicateResourceException(
                    "Request with Idempotency-Key '" + key + "' is still in progress. Please retry.");
        }

        if (record.getStatus() == IdempotencyStatus.FAILED) {
            metrics.recordIdempotencyOutcome("replayed_failed");
            HttpStatus status = record.getResponseStatus() != null
                    ? HttpStatus.valueOf(record.getResponseStatus())
                    : HttpStatus.UNPROCESSABLE_ENTITY;
            throw new ApiException(status, record.getResponseBody() != null
                    ? record.getResponseBody()
                    : "Previous request with this Idempotency-Key failed");
        }

        metrics.recordIdempotencyOutcome("replayed");
        return deserialize(record.getResponseBody(), responseType);
    }

    private IdempotencyRecord awaitCompletion(Long customerId, String endpoint, String key) {
        IdempotencyRecord record = storeService.findExisting(customerId, endpoint, key)
                .orElseThrow(() -> new IllegalStateException("Idempotency record disappeared unexpectedly"));
        int attempts = 0;
        while (record.getStatus() == IdempotencyStatus.IN_PROGRESS && attempts < 30) {
            try {
                Thread.sleep(50);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                break;
            }
            record = storeService.findExisting(customerId, endpoint, key).orElse(record);
            attempts++;
        }
        return record;
    }

    public String computeFingerprint(Object payload) {
        try {
            String json = objectMapper.writeValueAsString(payload);
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(json.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (JsonProcessingException | NoSuchAlgorithmException ex) {
            throw new IllegalStateException("Failed to compute request fingerprint", ex);
        }
    }

    private String serialize(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to serialize idempotent response", ex);
        }
    }

    private <T> T deserialize(String json, Class<T> type) {
        try {
            return objectMapper.readValue(json, type);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to deserialize cached idempotent response", ex);
        }
    }
}
