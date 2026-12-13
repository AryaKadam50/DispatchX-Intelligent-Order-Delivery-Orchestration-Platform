package com.dispatchx.eta.dto;

import java.util.List;

public record EtaAnalyticsResponse(
        long totalPredictions,
        long completedComparisons,
        long mlPredictionsCount,
        long fallbackPredictionsCount,
        Double meanAbsoluteErrorMinutes,
        Double averageSignedErrorMinutes,
        List<ComparisonPoint> actualVsPredicted
) {
    public record ComparisonPoint(
            Long orderId,
            String orderNumber,
            Double predictedMinutes,
            Double actualMinutes,
            Double absoluteErrorMinutes,
            String predictionSource
    ) {
    }
}
