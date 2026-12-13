package com.dispatchx.outbox.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "dispatchx.kafka.enabled", havingValue = "true")
public class KafkaOrderEventListener {

    private final DomainEventConsumer domainEventConsumer;
    private final ObjectMapper objectMapper;

    public KafkaOrderEventListener(DomainEventConsumer domainEventConsumer, ObjectMapper objectMapper) {
        this.domainEventConsumer = domainEventConsumer;
        this.objectMapper = objectMapper;
    }

    @KafkaListener(topics = "${dispatchx.kafka.topic}", groupId = "${spring.kafka.consumer.group-id}")
    public void onMessage(String message) throws Exception {
        JsonNode root = objectMapper.readTree(message);
        domainEventConsumer.consumeIdempotently(
                root.path("eventId").asText(),
                root.path("eventType").asText(),
                root.path("aggregateId").asText(),
                root.path("payload").asText(),
                "kafka-order-consumer"
        );
    }
}
