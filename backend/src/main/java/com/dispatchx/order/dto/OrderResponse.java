package com.dispatchx.order.dto;

import com.dispatchx.eta.dto.EtaPredictionResponse;
import com.dispatchx.order.entity.Order;
import com.dispatchx.order.entity.OrderStatus;
import com.dispatchx.payment.entity.Payment;
import com.dispatchx.payment.entity.PaymentMethod;
import com.dispatchx.payment.entity.PaymentStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Set;

public record OrderResponse(
        Long id,
        String orderNumber,
        Long customerId,
        String customerName,
        Long storeId,
        String storeName,
        String storeZone,
        OrderStatus status,
        Set<OrderStatus> allowedNextStatuses,
        BigDecimal subtotalAmount,
        BigDecimal deliveryFee,
        BigDecimal totalAmount,
        String deliveryAddress,
        String deliveryZone,
        String failureReason,
        List<OrderItemResponse> items,
        PaymentSummary payment,
        EtaPredictionResponse etaPrediction,
        Instant createdAt,
        Instant updatedAt
) {
    public record PaymentSummary(
            Long paymentId,
            String paymentReference,
            PaymentMethod method,
            PaymentStatus status,
            String failureReason
    ) {
        public static PaymentSummary from(Payment payment) {
            if (payment == null) {
                return null;
            }
            return new PaymentSummary(
                    payment.getId(),
                    payment.getPaymentReference(),
                    payment.getMethod(),
                    payment.getStatus(),
                    payment.getFailureReason()
            );
        }
    }

    public static OrderResponse from(Order order, Payment payment, boolean includeItems) {
        return from(order, payment, null, includeItems);
    }

    public static OrderResponse from(
            Order order,
            Payment payment,
            EtaPredictionResponse etaPrediction,
            boolean includeItems
    ) {
        List<OrderItemResponse> itemList = includeItems
                ? order.getItems().stream().map(OrderItemResponse::from).toList()
                : List.of();
        return new OrderResponse(
                order.getId(),
                order.getOrderNumber(),
                order.getCustomer().getId(),
                order.getCustomer().getUser().getFullName(),
                order.getStore().getId(),
                order.getStore().getName(),
                order.getStore().getZone(),
                order.getStatus(),
                order.getStatus().allowedTransitions(),
                order.getSubtotalAmount(),
                order.getDeliveryFee(),
                order.getTotalAmount(),
                order.getDeliveryAddress(),
                order.getDeliveryZone(),
                order.getFailureReason(),
                itemList,
                PaymentSummary.from(payment),
                etaPrediction,
                order.getCreatedAt(),
                order.getUpdatedAt()
        );
    }
}
