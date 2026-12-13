package com.dispatchx.outbox.service;

import com.dispatchx.common.dto.PagedResponse;
import com.dispatchx.common.exception.ResourceNotFoundException;
import com.dispatchx.common.observability.DispatchXMetrics;
import com.dispatchx.common.observability.RequestCorrelationFilter;
import com.dispatchx.outbox.dto.OutboxEventResponse;
import com.dispatchx.outbox.entity.OutboxEvent;
import com.dispatchx.outbox.entity.OutboxStatus;
import com.dispatchx.outbox.repository.OutboxEventRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class OutboxService {

    private static final Logger log = LoggerFactory.getLogger(OutboxService.class);

    private final OutboxEventRepository outboxEventRepository;
    private final EventPublisher eventPublisher;
    private final ObjectMapper objectMapper;
    private final int batchSize;
    private final int maxRetries;
    private final DispatchXMetrics metrics;

    public OutboxService(
            OutboxEventRepository outboxEventRepository,
            EventPublisher eventPublisher,
            ObjectMapper objectMapper,
            int batchSize,
            int maxRetries
    ) {
        this(outboxEventRepository, eventPublisher, objectMapper, batchSize, maxRetries, DispatchXMetrics.noop());
    }

    @Autowired
    public OutboxService(
            OutboxEventRepository outboxEventRepository,
            EventPublisher eventPublisher,
            ObjectMapper objectMapper,
            @Value("${dispatchx.outbox.batch-size:50}") int batchSize,
            @Value("${dispatchx.outbox.max-retries:5}") int maxRetries,
            DispatchXMetrics metrics
    ) {
        this.outboxEventRepository = outboxEventRepository;
        this.eventPublisher = eventPublisher;
        this.objectMapper = objectMapper;
        this.batchSize = batchSize;
        this.maxRetries = maxRetries;
        this.metrics = metrics;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public OutboxEvent recordEvent(String aggregateType, String aggregateId, String eventType, Object payload) {
        String serialized = serializePayload(payload);
        OutboxEvent event = new OutboxEvent(
                UUID.randomUUID().toString(),
                aggregateType,
                aggregateId,
                eventType,
                serialized,
                maxRetries
        );
        return outboxEventRepository.save(event);
    }

    @Transactional
    public int relayPendingEvents() {
        List<OutboxEvent> dueEvents = outboxEventRepository.findDueEvents(
                Instant.now(), PageRequest.of(0, batchSize));
        int publishedCount = 0;
        for (OutboxEvent event : dueEvents) {
            if (relaySingleEvent(event)) {
                publishedCount++;
            }
        }
        metrics.refreshOutboxGauges();
        return publishedCount;
    }

    @Transactional
    public OutboxEventResponse retryEvent(Long outboxId) {
        OutboxEvent event = outboxEventRepository.findById(outboxId)
                .orElseThrow(() -> new ResourceNotFoundException("Outbox event not found: " + outboxId));
        if (event.getStatus() == OutboxStatus.PUBLISHED) {
            return OutboxEventResponse.from(event);
        }
        event.setNextAttemptAt(Instant.now());
        relaySingleEvent(event);
        metrics.refreshOutboxGauges();
        return OutboxEventResponse.from(event);
    }

    @Transactional(readOnly = true)
    public PagedResponse<OutboxEventResponse> getOutboxEvents(OutboxStatus status, int page, int size) {
        Pageable pageable = PageRequest.of(page, Math.min(size, 50));
        Page<OutboxEvent> events = status == null
                ? outboxEventRepository.findAllByOrderByCreatedAtDesc(pageable)
                : outboxEventRepository.findByStatusOrderByCreatedAtDesc(status, pageable);
        return PagedResponse.from(events.map(OutboxEventResponse::from));
    }

    private boolean relaySingleEvent(OutboxEvent event) {
        if (event.getStatus() == OutboxStatus.PUBLISHED) {
            return false;
        }
        String previousCorrelation = MDC.get(RequestCorrelationFilter.MDC_CORRELATION_ID);
        boolean addedCorrelation = false;
        if (previousCorrelation == null && event.getEventId() != null) {
            MDC.put(RequestCorrelationFilter.MDC_CORRELATION_ID, "outbox-" + event.getEventId());
            addedCorrelation = true;
        }
        try {
            eventPublisher.publish(event);
            event.setStatus(OutboxStatus.PUBLISHED);
            event.setPublishedAt(Instant.now());
            event.setLastError(null);
            outboxEventRepository.save(event);
            return true;
        } catch (Exception ex) {
            int nextRetry = event.getRetryCount() + 1;
            event.setRetryCount(nextRetry);
            String errMsg = ex.getMessage() != null ? ex.getMessage() : ex.getClass().getSimpleName();
            event.setLastError(errMsg.length() > 490 ? errMsg.substring(0, 490) : errMsg);

            metrics.recordOutboxRetry();
            if (nextRetry >= event.getMaxRetries()) {
                event.setStatus(OutboxStatus.DEAD_LETTER);
                metrics.recordOutboxDeadLetter();
                log.error("Outbox event moved to DEAD_LETTER id={} type={} retries={}",
                        event.getId(), event.getEventType(), nextRetry);
            } else {
                event.setStatus(OutboxStatus.FAILED);
                long backoffSeconds = (long) Math.pow(2, nextRetry) * 5L;
                event.setNextAttemptAt(Instant.now().plusSeconds(backoffSeconds));
                log.warn("Outbox relay failed id={} type={} retry={}/{} nextAttemptIn={}s",
                        event.getId(), event.getEventType(), nextRetry, event.getMaxRetries(), backoffSeconds);
            }
            outboxEventRepository.save(event);
            return false;
        } finally {
            if (addedCorrelation) {
                MDC.remove(RequestCorrelationFilter.MDC_CORRELATION_ID);
            }
        }
    }

    private String serializePayload(Object payload) {
        if (payload instanceof String str) {
            return str;
        }
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to serialize outbox payload", ex);
        }
    }
}
