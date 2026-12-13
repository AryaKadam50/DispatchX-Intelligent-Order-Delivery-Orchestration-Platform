package com.dispatchx.eta.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

public record MlEtaRequest(
        @JsonProperty("order_id") Long orderId,
        @JsonProperty("distance_km") double distanceKm,
        @JsonProperty("store_prep_time_minutes") double storePrepTimeMinutes,
        @JsonProperty("partner_workload_ratio") double partnerWorkloadRatio,
        @JsonProperty("active_deliveries_count") int activeDeliveriesCount,
        @JsonProperty("hour_of_day") int hourOfDay,
        @JsonProperty("day_of_week") int dayOfWeek,
        @JsonProperty("partner_avg_delivery_minutes") double partnerAvgDeliveryMinutes,
        @JsonProperty("prep_delay_minutes") double prepDelayMinutes
) {
}
