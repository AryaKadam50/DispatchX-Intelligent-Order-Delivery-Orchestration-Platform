package com.dispatchx.payment.dto;

import com.dispatchx.payment.entity.Payment;
import com.dispatchx.payment.entity.PaymentMethod;
import com.dispatchx.payment.entity.PaymentStatus;

import java.math.BigDecimal;
import java.time.Instant;

public record PaymentResponse(
        Long paymentId,
        Long orderId,
        String orderNumber,
        String paymentReference,
        BigDecimal amount,
        PaymentMethod method,
        PaymentStatus status,
        String failureReason,
        Instant createdAt
) {
    public static PaymentResponse from(Payment payment) {
        return new PaymentResponse(
                payment.getId(),
                payment.getOrder().getId(),
                payment.getOrder().getOrderNumber(),
                payment.getPaymentReference(),
                payment.getAmount(),
                payment.getMethod(),
                payment.getStatus(),
                payment.getFailureReason(),
                payment.getCreatedAt()
        );
    }
}
