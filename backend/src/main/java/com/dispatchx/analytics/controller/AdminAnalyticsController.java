package com.dispatchx.analytics.controller;

import com.dispatchx.analytics.dto.PlatformSummaryResponse;
import com.dispatchx.cache.CatalogCacheService;
import com.dispatchx.common.dto.ApiResponse;
import com.dispatchx.delivery.entity.AvailabilityStatus;
import com.dispatchx.delivery.repository.DeliveryPartnerRepository;
import com.dispatchx.delivery.repository.DeliveryRepository;
import com.dispatchx.order.repository.OrderRepository;
import com.dispatchx.outbox.entity.OutboxStatus;
import com.dispatchx.outbox.repository.OutboxEventRepository;
import com.dispatchx.payment.entity.PaymentStatus;
import com.dispatchx.payment.repository.PaymentRepository;
import com.dispatchx.product.repository.ProductRepository;
import com.dispatchx.store.repository.StoreRepository;
import com.dispatchx.user.repository.UserRepository;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;

@RestController
@RequestMapping("/api/v1/admin")
@Tag(name = "Admin Analytics", description = "Admin-only operational metrics")
public class AdminAnalyticsController {

    private final UserRepository userRepository;
    private final StoreRepository storeRepository;
    private final ProductRepository productRepository;
    private final DeliveryPartnerRepository deliveryPartnerRepository;
    private final DeliveryRepository deliveryRepository;
    private final OrderRepository orderRepository;
    private final PaymentRepository paymentRepository;
    private final OutboxEventRepository outboxEventRepository;
    private final CatalogCacheService catalogCacheService;
    private final boolean kafkaEnabled;

    public AdminAnalyticsController(
            UserRepository userRepository,
            StoreRepository storeRepository,
            ProductRepository productRepository,
            DeliveryPartnerRepository deliveryPartnerRepository,
            DeliveryRepository deliveryRepository,
            OrderRepository orderRepository,
            PaymentRepository paymentRepository,
            OutboxEventRepository outboxEventRepository,
            CatalogCacheService catalogCacheService,
            @Value("${dispatchx.kafka.enabled:false}") boolean kafkaEnabled
    ) {
        this.userRepository = userRepository;
        this.storeRepository = storeRepository;
        this.productRepository = productRepository;
        this.deliveryPartnerRepository = deliveryPartnerRepository;
        this.deliveryRepository = deliveryRepository;
        this.orderRepository = orderRepository;
        this.paymentRepository = paymentRepository;
        this.outboxEventRepository = outboxEventRepository;
        this.catalogCacheService = catalogCacheService;
        this.kafkaEnabled = kafkaEnabled;
    }

    @GetMapping("/summary")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Get platform operational metrics including deliveries, outbox, and infra toggles (Admin only)")
    public ResponseEntity<ApiResponse<PlatformSummaryResponse>> getSummary() {
        long availablePartners = deliveryPartnerRepository.findAll().stream()
                .filter(p -> p.getAvailabilityStatus() == AvailabilityStatus.AVAILABLE)
                .count();
        BigDecimal revenue = paymentRepository.findAll().stream()
                .filter(p -> p.getStatus() == PaymentStatus.SUCCEEDED)
                .map(p -> p.getAmount())
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        long pendingOutbox = outboxEventRepository.countByStatus(OutboxStatus.PENDING);
        long publishedOutbox = outboxEventRepository.countByStatus(OutboxStatus.PUBLISHED);
        long failedOutbox = outboxEventRepository.countByStatus(OutboxStatus.FAILED)
                + outboxEventRepository.countByStatus(OutboxStatus.DEAD_LETTER);

        PlatformSummaryResponse summary = new PlatformSummaryResponse(
                userRepository.count(),
                storeRepository.findByActiveTrue().size(),
                productRepository.count(),
                availablePartners,
                orderRepository.count(),
                revenue,
                deliveryRepository.count(),
                pendingOutbox,
                publishedOutbox,
                failedOutbox,
                kafkaEnabled,
                catalogCacheService.isRedisBacked()
        );
        return ResponseEntity.ok(ApiResponse.ok(summary));
    }
}
