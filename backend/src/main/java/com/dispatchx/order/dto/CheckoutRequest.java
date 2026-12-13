package com.dispatchx.order.dto;

import com.dispatchx.payment.entity.PaymentMethod;
import com.dispatchx.payment.service.SimulatedPaymentGateway;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CheckoutRequest(
        @Size(max = 300, message = "Delivery address cannot exceed 300 characters")
        String deliveryAddress,

        @Size(max = 80, message = "Delivery zone cannot exceed 80 characters")
        String deliveryZone,

        Double deliveryLatitude,
        Double deliveryLongitude,

        @NotNull(message = "Payment method is required")
        PaymentMethod paymentMethod,

        SimulatedPaymentGateway.SimulatedOutcome simulatePaymentOutcome,

        @Size(max = 80, message = "Payment token cannot exceed 80 characters")
        String paymentToken
) {
}
