package com.dispatchx.outbox.service;

import com.dispatchx.outbox.entity.OutboxEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "dispatchx.kafka.enabled", havingValue = "false", matchIfMissing = true)
public class InProcessEventPublisher implements EventPublisher {

    private static final Logger log = LoggerFactory.getLogger(InProcessEventPublisher.class);

    private final DomainEventConsumer domainEventConsumer;

    public InProcessEventPublisher(DomainEventConsumer domainEventConsumer) {
        this.domainEventConsumer = domainEventConsumer;
    }

    @Override
    public void publish(OutboxEvent event) {
        log.debug("Publishing outbox event in-process (Kafka disabled): type={} eventId={}",
                event.getEventType(), event.getEventId());
        domainEventConsumer.consumeIdempotently(
                event.getEventId(),
                event.getEventType(),
                event.getAggregateId(),
                event.getPayload(),
                DomainEventConsumer.DEFAULT_CONSUMER_GROUP
        );
    }
}
