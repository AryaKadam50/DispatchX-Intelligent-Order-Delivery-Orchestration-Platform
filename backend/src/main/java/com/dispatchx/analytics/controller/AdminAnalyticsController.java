package com.dispatchx.analytics.controller;

import com.dispatchx.analytics.dto.PlatformSummaryResponse;
import com.dispatchx.common.dto.ApiResponse;
import com.dispatchx.delivery.entity.AvailabilityStatus;
import com.dispatchx.delivery.repository.DeliveryPartnerRepository;
import com.dispatchx.product.repository.ProductRepository;
import com.dispatchx.store.repository.StoreRepository;
import com.dispatchx.user.repository.UserRepository;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin")
@Tag(name = "Admin Analytics", description = "Admin-only operational metrics")
public class AdminAnalyticsController {

    private final UserRepository userRepository;
    private final StoreRepository storeRepository;
    private final ProductRepository productRepository;
    private final DeliveryPartnerRepository deliveryPartnerRepository;

    public AdminAnalyticsController(
            UserRepository userRepository,
            StoreRepository storeRepository,
            ProductRepository productRepository,
            DeliveryPartnerRepository deliveryPartnerRepository
    ) {
        this.userRepository = userRepository;
        this.storeRepository = storeRepository;
        this.productRepository = productRepository;
        this.deliveryPartnerRepository = deliveryPartnerRepository;
    }

    @GetMapping("/summary")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Get foundational platform entity counts (Admin only)")
    public ResponseEntity<ApiResponse<PlatformSummaryResponse>> getSummary() {
        long availablePartners = deliveryPartnerRepository.findAll().stream()
                .filter(p -> p.getAvailabilityStatus() == AvailabilityStatus.AVAILABLE)
                .count();
        PlatformSummaryResponse summary = new PlatformSummaryResponse(
                userRepository.count(),
                storeRepository.findByActiveTrue().size(),
                productRepository.count(),
                availablePartners
        );
        return ResponseEntity.ok(ApiResponse.ok(summary));
    }
}
