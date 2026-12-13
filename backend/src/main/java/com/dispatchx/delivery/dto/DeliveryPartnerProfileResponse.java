package com.dispatchx.delivery.dto;

import com.dispatchx.delivery.entity.AvailabilityStatus;
import com.dispatchx.delivery.entity.DeliveryPartner;

public record DeliveryPartnerProfileResponse(
        Long partnerId,
        String fullName,
        String email,
        String zone,
        Double latitude,
        Double longitude,
        AvailabilityStatus availabilityStatus,
        Integer activeDeliveriesCount,
        Integer maxActiveDeliveries,
        Double avgDeliveryTimeMinutes,
        Double rating,
        String vehicleType
) {
    public static DeliveryPartnerProfileResponse from(DeliveryPartner partner) {
        return new DeliveryPartnerProfileResponse(
                partner.getId(),
                partner.getUser().getFullName(),
                partner.getUser().getEmail(),
                partner.getZone(),
                partner.getLatitude(),
                partner.getLongitude(),
                partner.getAvailabilityStatus(),
                partner.getActiveDeliveriesCount(),
                partner.getMaxActiveDeliveries(),
                partner.getAvgDeliveryTimeMinutes(),
                partner.getRating(),
                partner.getVehicleType()
        );
    }
}
