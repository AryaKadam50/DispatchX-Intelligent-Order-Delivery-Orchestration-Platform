package com.dispatchx.delivery.controller;

import com.dispatchx.auth.security.UserPrincipal;
import com.dispatchx.common.dto.ApiResponse;
import com.dispatchx.common.exception.ResourceNotFoundException;
import com.dispatchx.delivery.dto.DeliveryPartnerProfileResponse;
import com.dispatchx.delivery.entity.DeliveryPartner;
import com.dispatchx.delivery.repository.DeliveryPartnerRepository;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/delivery")
@Tag(name = "Delivery Partner", description = "Delivery partner operations")
public class DeliveryPartnerController {

    private final DeliveryPartnerRepository deliveryPartnerRepository;

    public DeliveryPartnerController(DeliveryPartnerRepository deliveryPartnerRepository) {
        this.deliveryPartnerRepository = deliveryPartnerRepository;
    }

    @GetMapping("/me")
    @PreAuthorize("hasRole('DELIVERY_PARTNER')")
    @Transactional(readOnly = true)
    @Operation(summary = "Get current delivery partner profile")
    public ResponseEntity<ApiResponse<DeliveryPartnerProfileResponse>> getMyProfile(
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        DeliveryPartner partner = deliveryPartnerRepository.findByUserId(principal.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Delivery partner profile not found"));
        return ResponseEntity.ok(ApiResponse.ok(DeliveryPartnerProfileResponse.from(partner)));
    }
}
