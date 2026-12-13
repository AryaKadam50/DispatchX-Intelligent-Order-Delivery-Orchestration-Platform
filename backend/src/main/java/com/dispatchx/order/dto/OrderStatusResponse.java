package com.dispatchx.order.dto;

import com.dispatchx.order.entity.Order;
import com.dispatchx.order.entity.OrderStatus;
import com.dispatchx.payment.entity.Payment;
import com.dispatchx.payment.entity.PaymentStatus;

import java.time.Instant;
import java.util.Set;

public record OrderStatusResponse(
        Long orderId,
        String orderNumber,
        OrderStatus status,
        Set<OrderStatus> allowedNextStatuses,
        PaymentStatus paymentStatus,
        String failureReason,
        Instant updatedAt
) {
    public static OrderStatusResponse from(Order order, Payment payment) {
        return new OrderStatusResponse(
                order.getId(),
                order.getOrderNumber(),
                order.getStatus(),
                order.getStatus().allowedTransitions(),
                payment != null ? payment.getStatus() : null,
                order.getFailureReason(),
                order.getUpdatedAt()
        );
    }
}
