package com.dispatchx.order.entity;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class OrderStatusTest {

    @Test
    void allowsHappyPathLifecycleTransitions() {
        assertThat(OrderStatus.CREATED.canTransitionTo(OrderStatus.INVENTORY_RESERVED)).isTrue();
        assertThat(OrderStatus.INVENTORY_RESERVED.canTransitionTo(OrderStatus.PAYMENT_CONFIRMED)).isTrue();
        assertThat(OrderStatus.PAYMENT_CONFIRMED.canTransitionTo(OrderStatus.PREPARING)).isTrue();
        assertThat(OrderStatus.PREPARING.canTransitionTo(OrderStatus.READY_FOR_PICKUP)).isTrue();
        assertThat(OrderStatus.READY_FOR_PICKUP.canTransitionTo(OrderStatus.OUT_FOR_DELIVERY)).isTrue();
        assertThat(OrderStatus.OUT_FOR_DELIVERY.canTransitionTo(OrderStatus.DELIVERED)).isTrue();
    }

    @Test
    void rejectsSkippingOrRevertingTerminalStates() {
        assertThat(OrderStatus.PAYMENT_CONFIRMED.canTransitionTo(OrderStatus.DELIVERED)).isFalse();
        assertThat(OrderStatus.CREATED.canTransitionTo(OrderStatus.PREPARING)).isFalse();
        assertThat(OrderStatus.DELIVERED.canTransitionTo(OrderStatus.CANCELLED)).isFalse();
        assertThat(OrderStatus.PAYMENT_FAILED.canTransitionTo(OrderStatus.PAYMENT_CONFIRMED)).isFalse();
        assertThat(OrderStatus.CANCELLED.isTerminal()).isTrue();
    }
}
