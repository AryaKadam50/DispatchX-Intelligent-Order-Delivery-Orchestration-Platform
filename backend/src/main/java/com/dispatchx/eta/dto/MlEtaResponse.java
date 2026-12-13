package com.dispatchx.eta.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

public record MlEtaResponse(
        @JsonProperty("order_id") Long orderId,
        @JsonProperty("predicted_duration_minutes") double predictedDurationMinutes,
        @JsonProperty("model_version") String modelVersion,
        @JsonProperty("selected_model") String selectedModel,
        @JsonProperty("prediction_status") String predictionStatus
) {
}
