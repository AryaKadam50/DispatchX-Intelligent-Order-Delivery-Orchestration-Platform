package com.dispatchx.outbox.service;

import com.dispatchx.outbox.entity.ProcessedEvent;
import com.dispatchx.outbox.repository.ProcessedEventRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DomainEventConsumer {

    private static final Logger log = LoggerFactory.getLogger(DomainEventConsumer.class);
    public static final String DEFAULT_CONSUMER_GROUP = "dispatchx-core-consumer";

    private final ProcessedEventRepository processedEventRepository;

    public DomainEventConsumer(ProcessedEventRepository processedEventRepository) {
        this.processedEventRepository = processedEventRepository;
    }

    @Transactional
    public boolean consumeIdempotently(
            String eventId,
            String eventType,
            String aggregateId,
            String payload,
            String consumerGroup
    ) {
        String effectiveGroup = (consumerGroup == null || consumerGroup.isBlank())
                ? DEFAULT_CONSUMER_GROUP
                : consumerGroup;

        if (processedEventRepository.existsByEventIdAndConsumerGroup(eventId, effectiveGroup)) {
            log.debug("Duplicate event skipped eventId={} group={}", eventId, effectiveGroup);
            return false;
        }

        try {
            processedEventRepository.saveAndFlush(new ProcessedEvent(eventId, effectiveGroup));
        } catch (DataIntegrityViolationException ex) {
            log.debug("Concurrent duplicate event skipped eventId={} group={}", eventId, effectiveGroup);
            return false;
        }

        log.info("Consumed domain event type={} aggregateId={} eventId={} group={}",
                eventType, aggregateId, eventId, effectiveGroup);
        return true;
    }
}
