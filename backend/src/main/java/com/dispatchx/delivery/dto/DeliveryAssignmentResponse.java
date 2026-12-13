package com.dispatchx.delivery.dto;

import com.dispatchx.delivery.entity.Delivery;
import com.dispatchx.delivery.entity.DeliveryStatus;
import com.dispatchx.eta.dto.EtaPredictionResponse;

import java.time.Instant;

public record DeliveryAssignmentResponse(
        Long deliveryId,
        Long orderId,
        String orderNumber,
        Long storeId,
        String storeName,
        String storeZone,
        Long partnerId,
        String partnerName,
        String partnerZone,
        String vehicleType,
        DeliveryStatus status,
        Double distanceKm,
        Double assignmentScore,
        String assignmentReason,
        Integer estimatedDeliveryMinutes,
        EtaPredictionResponse etaPrediction,
        Instant assignedAt,
        Instant acceptedAt,
        Instant pickedUpAt,
        Instant deliveredAt
) {
    public static DeliveryAssignmentResponse from(Delivery delivery) {
        return from(delivery, null);
    }

    public static DeliveryAssignmentResponse from(Delivery delivery, EtaPredictionResponse etaPrediction) {
        return new DeliveryAssignmentResponse(
                delivery.getId(),
                delivery.getOrder().getId(),
                delivery.getOrder().getOrderNumber(),
                delivery.getOrder().getStore().getId(),
                delivery.getOrder().getStore().getName(),
                delivery.getOrder().getStore().getZone(),
                delivery.getDeliveryPartner().getId(),
                delivery.getDeliveryPartner().getUser().getFullName(),
                delivery.getDeliveryPartner().getZone(),
                delivery.getDeliveryPartner().getVehicleType(),
                delivery.getStatus(),
                delivery.getDistanceKm(),
                delivery.getAssignmentScore(),
                delivery.getAssignmentReason(),
                delivery.getEstimatedDeliveryMinutes(),
                etaPrediction,
                delivery.getAssignedAt(),
                delivery.getAcceptedAt(),
                delivery.getPickedUpAt(),
                delivery.getDeliveredAt()
        );
    }
}
