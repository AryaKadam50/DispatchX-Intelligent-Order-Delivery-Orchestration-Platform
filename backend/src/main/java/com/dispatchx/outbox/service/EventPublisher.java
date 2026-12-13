package com.dispatchx.outbox.service;

import com.dispatchx.outbox.entity.OutboxEvent;

public interface EventPublisher {
    void publish(OutboxEvent event);
}
