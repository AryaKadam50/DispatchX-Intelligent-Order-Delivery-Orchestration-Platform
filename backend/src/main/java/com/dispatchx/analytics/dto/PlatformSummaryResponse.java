package com.dispatchx.analytics.dto;

public record PlatformSummaryResponse(
        long totalUsers,
        long activeStores,
        long totalProducts,
        long availableDeliveryPartners
) {
}
