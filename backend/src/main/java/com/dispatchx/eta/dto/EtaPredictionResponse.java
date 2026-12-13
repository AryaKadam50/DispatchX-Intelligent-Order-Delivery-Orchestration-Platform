package com.dispatchx.eta.dto;

import com.dispatchx.eta.entity.EtaPrediction;
import com.dispatchx.eta.entity.PredictionSource;

import java.time.Instant;

public record EtaPredictionResponse(
        Long predictionId,
        Long orderId,
        String orderNumber,
        Double distanceKm,
        Double predictedDurationMinutes,
        Instant estimatedArrivalAt,
        Double actualDurationMinutes,
        Double predictionErrorMinutes,
        Double absoluteErrorMinutes,
        PredictionSource predictionSource,
        String modelVersion,
        String predictionStatus,
        boolean overdue,
        Instant createdAt
) {
    public static EtaPredictionResponse from(EtaPrediction p) {
        boolean isOverdue = p.getActualDurationMinutes() == null
                && p.getEstimatedArrivalAt() != null
                && Instant.now().isAfter(p.getEstimatedArrivalAt());
        return new EtaPredictionResponse(
                p.getId(),
                p.getOrder().getId(),
                p.getOrder().getOrderNumber(),
                p.getDistanceKm(),
                p.getPredictedDurationMinutes(),
                p.getEstimatedArrivalAt(),
                p.getActualDurationMinutes(),
                p.getPredictionErrorMinutes(),
                p.getAbsoluteErrorMinutes(),
                p.getPredictionSource(),
                p.getModelVersion(),
                p.getPredictionStatus(),
                isOverdue,
                p.getCreatedAt()
        );
    }
}
