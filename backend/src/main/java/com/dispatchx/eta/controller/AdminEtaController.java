package com.dispatchx.eta.controller;

import com.dispatchx.common.dto.ApiResponse;
import com.dispatchx.eta.dto.EtaAnalyticsResponse;
import com.dispatchx.eta.dto.EtaPredictionResponse;
import com.dispatchx.eta.service.EtaPredictionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/admin/eta")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Admin ETA Analytics", description = "ETA prediction accuracy, history, and recalculation")
public class AdminEtaController {

    private final EtaPredictionService etaPredictionService;

    public AdminEtaController(EtaPredictionService etaPredictionService) {
        this.etaPredictionService = etaPredictionService;
    }

    @GetMapping("/analytics")
    @Operation(summary = "Get MAE, prediction source breakdown, and actual-vs-predicted comparisons")
    public ResponseEntity<ApiResponse<EtaAnalyticsResponse>> getEtaAnalytics() {
        return ResponseEntity.ok(ApiResponse.ok(etaPredictionService.getEtaAnalytics()));
    }

    @GetMapping("/orders/{orderId}/history")
    @Operation(summary = "View prediction history for an order")
    public ResponseEntity<ApiResponse<List<EtaPredictionResponse>>> getOrderEtaHistory(@PathVariable Long orderId) {
        return ResponseEntity.ok(ApiResponse.ok(etaPredictionService.getPredictionHistoryForOrder(orderId)));
    }

    @PostMapping("/orders/{orderId}/recalculate")
    @Operation(summary = "Recalculate ETA prediction for an assigned order")
    public ResponseEntity<ApiResponse<EtaPredictionResponse>> recalculateOrderEta(@PathVariable Long orderId) {
        return ResponseEntity.ok(ApiResponse.ok(
                "ETA prediction recalculated", etaPredictionService.recalculateForOrder(orderId)));
    }
}
