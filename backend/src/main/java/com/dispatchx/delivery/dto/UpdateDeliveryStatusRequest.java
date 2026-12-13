package com.dispatchx.delivery.dto;

import com.dispatchx.delivery.entity.DeliveryStatus;
import jakarta.validation.constraints.NotNull;

public record UpdateDeliveryStatusRequest(
        @NotNull(message = "Target delivery status is required")
        DeliveryStatus status
) {
}
