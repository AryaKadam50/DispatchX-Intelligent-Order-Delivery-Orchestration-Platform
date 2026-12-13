package com.dispatchx.store.dto;

import jakarta.validation.constraints.*;

public record StoreRequest(
        @NotBlank(message = "Store name is required")
        @Size(max = 140, message = "Store name cannot exceed 140 characters")
        String name,

        @NotBlank(message = "Zone is required")
        @Size(max = 80, message = "Zone cannot exceed 80 characters")
        String zone,

        @NotBlank(message = "Address is required")
        @Size(max = 300, message = "Address cannot exceed 300 characters")
        String address,

        @NotNull(message = "Latitude is required")
        @DecimalMin(value = "-90.0", message = "Latitude must be >= -90")
        @DecimalMax(value = "90.0", message = "Latitude must be <= 90")
        Double latitude,

        @NotNull(message = "Longitude is required")
        @DecimalMin(value = "-180.0", message = "Longitude must be >= -180")
        @DecimalMax(value = "180.0", message = "Longitude must be <= 180")
        Double longitude,

        @NotNull(message = "Average preparation time is required")
        @Min(value = 1, message = "Average prep time must be at least 1 minute")
        @Max(value = 120, message = "Average prep time cannot exceed 120 minutes")
        Integer avgPrepTimeMinutes
) {
}
