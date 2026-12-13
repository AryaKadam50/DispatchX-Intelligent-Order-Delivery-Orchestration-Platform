package com.dispatchx.delivery.dto;

import com.dispatchx.delivery.entity.AvailabilityStatus;
import jakarta.validation.constraints.NotNull;

public record UpdateAvailabilityRequest(
        @NotNull(message = "Availability status is required")
        AvailabilityStatus availabilityStatus
) {
}
