package com.dispatchx.delivery.controller;

import com.dispatchx.common.dto.ApiResponse;
import com.dispatchx.common.dto.PagedResponse;
import com.dispatchx.delivery.dto.DeliveryAssignmentResponse;
import com.dispatchx.delivery.dto.DeliveryPartnerProfileResponse;
import com.dispatchx.delivery.service.DeliveryAssignmentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/admin")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Admin Deliveries", description = "Admin delivery assignment and monitoring")
public class AdminDeliveryController {

    private final DeliveryAssignmentService assignmentService;

    public AdminDeliveryController(DeliveryAssignmentService assignmentService) {
        this.assignmentService = assignmentService;
    }

    @PostMapping("/orders/{orderId}/assign-delivery")
    @Operation(summary = "Assign optimal available delivery partner to an order using weighted scoring")
    public ResponseEntity<ApiResponse<DeliveryAssignmentResponse>> assignDelivery(@PathVariable Long orderId) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Delivery partner assigned", assignmentService.assignBestPartner(orderId)));
    }

    @GetMapping("/deliveries")
    @Operation(summary = "List all delivery assignments")
    public ResponseEntity<ApiResponse<PagedResponse<DeliveryAssignmentResponse>>> listDeliveries(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return ResponseEntity.ok(ApiResponse.ok(assignmentService.listAllDeliveries(page, size)));
    }

    @GetMapping("/deliveries/order/{orderId}")
    @Operation(summary = "View delivery assignment score and selection explanation for an order")
    public ResponseEntity<ApiResponse<DeliveryAssignmentResponse>> getAssignmentByOrder(@PathVariable Long orderId) {
        return ResponseEntity.ok(ApiResponse.ok(assignmentService.getAssignmentByOrder(orderId)));
    }

    @GetMapping("/delivery-partners")
    @Operation(summary = "List all delivery partners and current workloads")
    public ResponseEntity<ApiResponse<List<DeliveryPartnerProfileResponse>>> listPartners() {
        return ResponseEntity.ok(ApiResponse.ok(assignmentService.listAllPartnersForAdmin()));
    }
}
