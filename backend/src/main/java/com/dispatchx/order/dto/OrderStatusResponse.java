package com.dispatchx.order.dto;

import com.dispatchx.eta.dto.EtaPredictionResponse;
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
        EtaPredictionResponse etaPrediction,
        String failureReason,
        Instant updatedAt
) {
    public static OrderStatusResponse from(Order order, Payment payment) {
        return from(order, payment, null);
    }

    public static OrderStatusResponse from(Order order, Payment payment, EtaPredictionResponse eta) {
        return new OrderStatusResponse(
                order.getId(),
                order.getOrderNumber(),
                order.getStatus(),
                order.getStatus().allowedTransitions(),
                payment != null ? payment.getStatus() : null,
                eta,
                order.getFailureReason(),
                order.getUpdatedAt()
        );
    }
}
