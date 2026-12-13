package com.dispatchx.delivery.controller;

import com.dispatchx.auth.security.UserPrincipal;
import com.dispatchx.common.dto.ApiResponse;
import com.dispatchx.common.exception.ResourceNotFoundException;
import com.dispatchx.delivery.dto.DeliveryAssignmentResponse;
import com.dispatchx.delivery.dto.DeliveryPartnerProfileResponse;
import com.dispatchx.delivery.dto.UpdateAvailabilityRequest;
import com.dispatchx.delivery.dto.UpdateDeliveryStatusRequest;
import com.dispatchx.delivery.entity.DeliveryPartner;
import com.dispatchx.delivery.repository.DeliveryPartnerRepository;
import com.dispatchx.delivery.service.DeliveryAssignmentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/delivery")
@PreAuthorize("hasRole('DELIVERY_PARTNER')")
@Tag(name = "Delivery Partner", description = "Delivery partner operations")
public class DeliveryPartnerController {

    private final DeliveryPartnerRepository deliveryPartnerRepository;
    private final DeliveryAssignmentService assignmentService;

    public DeliveryPartnerController(
            DeliveryPartnerRepository deliveryPartnerRepository,
            DeliveryAssignmentService assignmentService
    ) {
        this.deliveryPartnerRepository = deliveryPartnerRepository;
        this.assignmentService = assignmentService;
    }

    @GetMapping("/me")
    @Transactional(readOnly = true)
    @Operation(summary = "Get current delivery partner profile")
    public ResponseEntity<ApiResponse<DeliveryPartnerProfileResponse>> getMyProfile(
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        DeliveryPartner partner = deliveryPartnerRepository.findByUserId(principal.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Delivery partner profile not found"));
        return ResponseEntity.ok(ApiResponse.ok(DeliveryPartnerProfileResponse.from(partner)));
    }

    @PatchMapping("/me/availability")
    @Operation(summary = "Toggle partner availability (AVAILABLE / OFFLINE)")
    public ResponseEntity<ApiResponse<DeliveryPartnerProfileResponse>> updateAvailability(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody UpdateAvailabilityRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Availability updated",
                assignmentService.updateAvailability(principal.getId(), request.availabilityStatus())));
    }

    @GetMapping("/assignments")
    @Operation(summary = "View deliveries assigned to current delivery partner")
    public ResponseEntity<ApiResponse<List<DeliveryAssignmentResponse>>> getMyAssignments(
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        return ResponseEntity.ok(ApiResponse.ok(assignmentService.getPartnerAssignments(principal.getId())));
    }

    @PatchMapping("/assignments/{deliveryId}/status")
    @Operation(summary = "Update status of an assigned delivery")
    public ResponseEntity<ApiResponse<DeliveryAssignmentResponse>> updateDeliveryStatus(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable Long deliveryId,
            @Valid @RequestBody UpdateDeliveryStatusRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Delivery status updated",
                assignmentService.updateDeliveryStatus(principal.getId(), deliveryId, request.status())));
    }
}
