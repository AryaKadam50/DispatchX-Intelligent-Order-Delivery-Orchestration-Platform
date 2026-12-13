package com.dispatchx.outbox.dto;

import com.dispatchx.outbox.entity.OutboxEvent;
import com.dispatchx.outbox.entity.OutboxStatus;

import java.time.Instant;

public record OutboxEventResponse(
        Long id,
        String eventId,
        String aggregateType,
        String aggregateId,
        String eventType,
        OutboxStatus status,
        int retryCount,
        int maxRetries,
        String lastError,
        Instant createdAt,
        Instant publishedAt
) {
    public static OutboxEventResponse from(OutboxEvent event) {
        return new OutboxEventResponse(
                event.getId(),
                event.getEventId(),
                event.getAggregateType(),
                event.getAggregateId(),
                event.getEventType(),
                event.getStatus(),
                event.getRetryCount(),
                event.getMaxRetries(),
                event.getLastError(),
                event.getCreatedAt(),
                event.getPublishedAt()
        );
    }
}
