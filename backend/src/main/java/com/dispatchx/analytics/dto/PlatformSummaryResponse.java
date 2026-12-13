package com.dispatchx.analytics.dto;

import java.math.BigDecimal;

public record PlatformSummaryResponse(
        long totalUsers,
        long activeStores,
        long totalProducts,
        long availableDeliveryPartners,
        long totalOrders,
        BigDecimal succeededRevenue,
        long totalDeliveries,
        long outboxPendingCount,
        long outboxPublishedCount,
        long outboxFailedCount,
        boolean kafkaEnabled,
        boolean redisCacheEnabled
) {
}
