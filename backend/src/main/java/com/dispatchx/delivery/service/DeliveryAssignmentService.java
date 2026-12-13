package com.dispatchx.delivery.service;

import com.dispatchx.common.dto.PagedResponse;
import com.dispatchx.common.exception.BusinessRuleException;
import com.dispatchx.common.exception.ResourceNotFoundException;
import com.dispatchx.common.exception.UnauthorizedAccessException;
import com.dispatchx.common.observability.DispatchXMetrics;
import com.dispatchx.delivery.dto.DeliveryAssignmentResponse;
import com.dispatchx.delivery.dto.DeliveryPartnerProfileResponse;
import com.dispatchx.delivery.entity.AvailabilityStatus;
import com.dispatchx.delivery.entity.Delivery;
import com.dispatchx.delivery.entity.DeliveryPartner;
import com.dispatchx.delivery.entity.DeliveryStatus;
import com.dispatchx.delivery.repository.DeliveryPartnerRepository;
import com.dispatchx.delivery.repository.DeliveryRepository;
import com.dispatchx.eta.dto.EtaPredictionResponse;
import com.dispatchx.eta.entity.EtaPrediction;
import com.dispatchx.eta.service.EtaPredictionService;
import com.dispatchx.order.entity.Order;
import com.dispatchx.order.entity.OrderStatus;
import com.dispatchx.order.repository.OrderRepository;
import com.dispatchx.outbox.service.OutboxService;
import com.dispatchx.store.entity.Store;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
public class DeliveryAssignmentService {

    private static final Logger log = LoggerFactory.getLogger(DeliveryAssignmentService.class);

    public record ScoredCandidate(
            DeliveryPartner partner,
            double distanceKm,
            double normalizedDistance,
            double normalizedWorkload,
            int predictedMinutes,
            double normalizedEta,
            double totalScore
    ) {
    }

    private final DeliveryRepository deliveryRepository;
    private final DeliveryPartnerRepository partnerRepository;
    private final OrderRepository orderRepository;
    private final OutboxService outboxService;
    private final EtaPredictionService etaPredictionService;
    private final double distanceWeight;
    private final double workloadWeight;
    private final double etaWeight;
    private final DispatchXMetrics metrics;

    public DeliveryAssignmentService(
            DeliveryRepository deliveryRepository,
            DeliveryPartnerRepository partnerRepository,
            OrderRepository orderRepository,
            OutboxService outboxService,
            EtaPredictionService etaPredictionService,
            double distanceWeight,
            double workloadWeight,
            double etaWeight
    ) {
        this(deliveryRepository, partnerRepository, orderRepository, outboxService, etaPredictionService,
                distanceWeight, workloadWeight, etaWeight, DispatchXMetrics.noop());
    }

    @Autowired
    public DeliveryAssignmentService(
            DeliveryRepository deliveryRepository,
            DeliveryPartnerRepository partnerRepository,
            OrderRepository orderRepository,
            OutboxService outboxService,
            EtaPredictionService etaPredictionService,
            @Value("${dispatchx.assignment.weights.distance:0.50}") double distanceWeight,
            @Value("${dispatchx.assignment.weights.workload:0.30}") double workloadWeight,
            @Value("${dispatchx.assignment.weights.eta:0.20}") double etaWeight,
            DispatchXMetrics metrics
    ) {
        this.deliveryRepository = deliveryRepository;
        this.partnerRepository = partnerRepository;
        this.orderRepository = orderRepository;
        this.outboxService = outboxService;
        this.etaPredictionService = etaPredictionService;
        this.distanceWeight = distanceWeight;
        this.workloadWeight = workloadWeight;
        this.etaWeight = etaWeight;
        this.metrics = metrics;
    }

    @Transactional
    public DeliveryAssignmentResponse assignBestPartner(Long orderId) {
        Order order = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found with id: " + orderId));

        Optional<Delivery> existing = deliveryRepository.findByOrderId(orderId);
        if (existing.isPresent()) {
            EtaPredictionResponse latestEta = etaPredictionService.getLatestEtaForOrder(orderId).orElse(null);
            return DeliveryAssignmentResponse.from(existing.get(), latestEta);
        }

        if (order.getStatus() != OrderStatus.PAYMENT_CONFIRMED
                && order.getStatus() != OrderStatus.PREPARING
                && order.getStatus() != OrderStatus.READY_FOR_PICKUP) {
            throw new BusinessRuleException(
                    "Order " + order.getOrderNumber() + " cannot be assigned a delivery partner in status "
                            + order.getStatus());
        }

        List<DeliveryPartner> eligible = partnerRepository.findAllEligiblePartners();
        if (eligible.isEmpty()) {
            throw new BusinessRuleException("No eligible delivery partners available");
        }

        Store store = order.getStore();
        List<DeliveryPartner> sameZone = eligible.stream()
                .filter(p -> p.getZone().equalsIgnoreCase(store.getZone()))
                .toList();
        List<DeliveryPartner> pool = sameZone.isEmpty() ? eligible : sameZone;

        List<ScoredCandidate> ranked = scoreCandidates(store, order, pool);

        for (ScoredCandidate candidate : ranked) {
            DeliveryPartner lockedPartner = partnerRepository.findByIdForUpdate(candidate.partner().getId())
                    .orElse(null);
            if (lockedPartner == null
                    || lockedPartner.getAvailabilityStatus() != AvailabilityStatus.AVAILABLE
                    || lockedPartner.getActiveDeliveriesCount() >= lockedPartner.getMaxActiveDeliveries()) {
                continue;
            }

            int nextCount = lockedPartner.getActiveDeliveriesCount() + 1;
            lockedPartner.setActiveDeliveriesCount(nextCount);
            if (nextCount >= lockedPartner.getMaxActiveDeliveries()) {
                lockedPartner.setAvailabilityStatus(AvailabilityStatus.BUSY);
            }
            partnerRepository.save(lockedPartner);

            EtaPrediction eta = etaPredictionService.predictAndSaveForAssignment(order, lockedPartner);
            int etaMinutes = (int) Math.max(1, Math.round(eta.getPredictedDurationMinutes()));

            String reason = String.format(
                    "Selected partner #%d (%s) from %d candidate(s): score=%.4f "
                            + "[distance=%.2fkm (norm=%.2f * w=%.2f), workload=%d/%d (norm=%.2f * w=%.2f), "
                            + "estTime=%dmin (norm=%.2f * w=%.2f)]",
                    lockedPartner.getId(),
                    lockedPartner.getUser().getFullName(),
                    ranked.size(),
                    candidate.totalScore(),
                    candidate.distanceKm(),
                    candidate.normalizedDistance(),
                    distanceWeight,
                    nextCount - 1,
                    lockedPartner.getMaxActiveDeliveries(),
                    candidate.normalizedWorkload(),
                    workloadWeight,
                    candidate.predictedMinutes(),
                    candidate.normalizedEta(),
                    etaWeight
            );

            Delivery delivery = deliveryRepository.save(new Delivery(
                    order,
                    lockedPartner,
                    candidate.distanceKm(),
                    candidate.totalScore(),
                    reason,
                    etaMinutes
            ));

            outboxService.recordEvent("Order", String.valueOf(order.getId()), "DeliveryAssigned", Map.of(
                    "orderId", order.getId(),
                    "orderNumber", order.getOrderNumber(),
                    "deliveryId", delivery.getId(),
                    "partnerId", lockedPartner.getId(),
                    "score", candidate.totalScore(),
                    "distanceKm", candidate.distanceKm(),
                    "predictedEtaMinutes", eta.getPredictedDurationMinutes(),
                    "predictionSource", eta.getPredictionSource().name()
            ));

            metrics.recordDeliveryAssigned(store.getZone(), eta.getPredictionSource().name());
            log.info("Assigned partnerId={} to order={} score={} eta={}m ({})",
                    lockedPartner.getId(), order.getOrderNumber(), candidate.totalScore(),
                    eta.getPredictedDurationMinutes(), eta.getPredictionSource());
            return DeliveryAssignmentResponse.from(delivery, EtaPredictionResponse.from(eta));
        }

        throw new BusinessRuleException("All candidate delivery partners reached capacity concurrently");
    }

    public List<ScoredCandidate> scoreCandidates(Store store, Order order, List<DeliveryPartner> candidates) {
        double maxDist = 1.0;
        double maxEta = 1.0;

        for (DeliveryPartner partner : candidates) {
            double storeToPartner = HaversineCalculator.distanceKm(
                    partner.getLatitude(), partner.getLongitude(),
                    store.getLatitude(), store.getLongitude());
            double storeToCustomer = (order.getDeliveryLatitude() != null && order.getDeliveryLongitude() != null)
                    ? HaversineCalculator.distanceKm(
                            store.getLatitude(), store.getLongitude(),
                            order.getDeliveryLatitude(), order.getDeliveryLongitude())
                    : 2.0;
            double totalDist = storeToPartner;
            int eta = (int) Math.max(5, Math.round(store.getAvgPrepTimeMinutes()
                    + (storeToPartner + storeToCustomer) * 2.5
                    + (partner.getAvgDeliveryTimeMinutes() * 0.25)));
            if (totalDist > maxDist) maxDist = totalDist;
            if (eta > maxEta) maxEta = eta;
        }

        final double denomDist = maxDist;
        final double denomEta = maxEta;

        return candidates.stream()
                .map(partner -> {
                    double storeToPartner = HaversineCalculator.distanceKm(
                            partner.getLatitude(), partner.getLongitude(),
                            store.getLatitude(), store.getLongitude());
                    double storeToCustomer = (order.getDeliveryLatitude() != null && order.getDeliveryLongitude() != null)
                            ? HaversineCalculator.distanceKm(
                                    store.getLatitude(), store.getLongitude(),
                                    order.getDeliveryLatitude(), order.getDeliveryLongitude())
                            : 2.0;
                    int predictedMin = (int) Math.max(5, Math.round(store.getAvgPrepTimeMinutes()
                            + (storeToPartner + storeToCustomer) * 2.5
                            + (partner.getAvgDeliveryTimeMinutes() * 0.25)));

                    double normDist = Math.round((storeToPartner / denomDist) * 10000.0) / 10000.0;
                    double normWork = Math.round(((double) partner.getActiveDeliveriesCount()
                            / partner.getMaxActiveDeliveries()) * 10000.0) / 10000.0;
                    double normEta = Math.round((predictedMin / denomEta) * 10000.0) / 10000.0;

                    double score = Math.round((distanceWeight * normDist
                            + workloadWeight * normWork
                            + etaWeight * normEta) * 10000.0) / 10000.0;

                    return new ScoredCandidate(
                            partner, storeToPartner, normDist, normWork, predictedMin, normEta, score);
                })
                .sorted(Comparator.comparingDouble(ScoredCandidate::totalScore)
                        .thenComparingLong(sc -> sc.partner().getId()))
                .toList();
    }

    @Transactional(readOnly = true)
    public DeliveryAssignmentResponse getAssignmentByOrder(Long orderId) {
        Delivery delivery = deliveryRepository.findByOrderId(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("No delivery assignment found for order: " + orderId));
        return DeliveryAssignmentResponse.from(
                delivery, etaPredictionService.getLatestEtaForOrder(orderId).orElse(null));
    }

    @Transactional(readOnly = true)
    public PagedResponse<DeliveryAssignmentResponse> listAllDeliveries(int page, int size) {
        return PagedResponse.from(
                deliveryRepository.findAllByOrderByAssignedAtDesc(PageRequest.of(page, Math.min(size, 50)))
                        .map(d -> DeliveryAssignmentResponse.from(
                                d, etaPredictionService.getLatestEtaForOrder(d.getOrder().getId()).orElse(null))));
    }

    @Transactional(readOnly = true)
    public List<DeliveryPartnerProfileResponse> listAllPartnersForAdmin() {
        return partnerRepository.findAllByOrderByIdAsc().stream()
                .map(DeliveryPartnerProfileResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<DeliveryAssignmentResponse> getPartnerAssignments(Long partnerUserId) {
        DeliveryPartner partner = partnerRepository.findByUserId(partnerUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Delivery partner profile not found"));
        return deliveryRepository.findByDeliveryPartnerIdOrderByAssignedAtDesc(partner.getId()).stream()
                .map(DeliveryAssignmentResponse::from)
                .toList();
    }

    @Transactional
    public DeliveryPartnerProfileResponse updateAvailability(Long partnerUserId, AvailabilityStatus requestedStatus) {
        DeliveryPartner partner = partnerRepository.findByUserId(partnerUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Delivery partner profile not found"));
        if (requestedStatus == AvailabilityStatus.AVAILABLE
                && partner.getActiveDeliveriesCount() >= partner.getMaxActiveDeliveries()) {
            throw new BusinessRuleException("Cannot mark AVAILABLE while at maximum active delivery capacity");
        }
        partner.setAvailabilityStatus(requestedStatus);
        return DeliveryPartnerProfileResponse.from(partnerRepository.save(partner));
    }

    @Transactional
    public DeliveryAssignmentResponse updateDeliveryStatus(
            Long partnerUserId,
            Long deliveryId,
            DeliveryStatus targetStatus
    ) {
        Delivery delivery = deliveryRepository.findDetailedById(deliveryId)
                .orElseThrow(() -> new ResourceNotFoundException("Delivery not found with id: " + deliveryId));
        DeliveryPartner partner = partnerRepository.findByIdForUpdate(delivery.getDeliveryPartner().getId())
                .orElseThrow(() -> new ResourceNotFoundException("Delivery partner not found"));

        if (!partner.getUser().getId().equals(partnerUserId)) {
            throw new UnauthorizedAccessException("You can only update deliveries assigned to you");
        }

        validateDeliveryTransition(delivery.getStatus(), targetStatus);
        delivery.setStatus(targetStatus);
        Order order = delivery.getOrder();

        if (targetStatus == DeliveryStatus.ACCEPTED) {
            delivery.setAcceptedAt(Instant.now());
        } else if (targetStatus == DeliveryStatus.PICKED_UP) {
            delivery.setPickedUpAt(Instant.now());
        } else if (targetStatus == DeliveryStatus.OUT_FOR_DELIVERY) {
            advanceOrderToOutForDelivery(order);
            outboxService.recordEvent("Order", String.valueOf(order.getId()), "DeliveryStarted", Map.of(
                    "orderId", order.getId(),
                    "orderNumber", order.getOrderNumber(),
                    "deliveryId", delivery.getId(),
                    "partnerId", partner.getId()
            ));
        } else if (targetStatus == DeliveryStatus.DELIVERED) {
            Instant deliveredAt = Instant.now();
            delivery.setDeliveredAt(deliveredAt);
            if (order.getStatus() != OrderStatus.OUT_FOR_DELIVERY) {
                advanceOrderToOutForDelivery(order);
            }
            order.transitionTo(OrderStatus.DELIVERED);
            orderRepository.save(order);
            releasePartnerCapacity(partner);
            etaPredictionService.recordActualDeliveryDuration(order, deliveredAt);
            outboxService.recordEvent("Order", String.valueOf(order.getId()), "OrderDelivered", Map.of(
                    "orderId", order.getId(),
                    "orderNumber", order.getOrderNumber(),
                    "deliveryId", delivery.getId(),
                    "partnerId", partner.getId()
            ));
            metrics.recordDeliveryCompleted(order.getDeliveryZone());
        } else if (targetStatus == DeliveryStatus.FAILED) {
            if (order.getStatus() == OrderStatus.OUT_FOR_DELIVERY) {
                order.transitionTo(OrderStatus.DELIVERY_FAILED);
                orderRepository.save(order);
            }
            releasePartnerCapacity(partner);
        }

        Delivery saved = deliveryRepository.save(delivery);
        return DeliveryAssignmentResponse.from(
                saved, etaPredictionService.getLatestEtaForOrder(order.getId()).orElse(null));
    }

    private void advanceOrderToOutForDelivery(Order order) {
        if (order.getStatus() == OrderStatus.PAYMENT_CONFIRMED) {
            order.transitionTo(OrderStatus.PREPARING);
        }
        if (order.getStatus() == OrderStatus.PREPARING) {
            order.transitionTo(OrderStatus.READY_FOR_PICKUP);
        }
        if (order.getStatus() == OrderStatus.READY_FOR_PICKUP) {
            order.transitionTo(OrderStatus.OUT_FOR_DELIVERY);
            orderRepository.save(order);
        }
    }

    private void releasePartnerCapacity(DeliveryPartner partner) {
        int nextCount = Math.max(0, partner.getActiveDeliveriesCount() - 1);
        partner.setActiveDeliveriesCount(nextCount);
        if (partner.getAvailabilityStatus() == AvailabilityStatus.BUSY
                && nextCount < partner.getMaxActiveDeliveries()) {
            partner.setAvailabilityStatus(AvailabilityStatus.AVAILABLE);
        }
        partnerRepository.save(partner);
    }

    private void validateDeliveryTransition(DeliveryStatus current, DeliveryStatus target) {
        boolean valid = switch (current) {
            case ASSIGNED -> target == DeliveryStatus.ACCEPTED || target == DeliveryStatus.OUT_FOR_DELIVERY || target == DeliveryStatus.CANCELLED;
            case ACCEPTED -> target == DeliveryStatus.PICKED_UP || target == DeliveryStatus.OUT_FOR_DELIVERY || target == DeliveryStatus.CANCELLED;
            case PICKED_UP -> target == DeliveryStatus.OUT_FOR_DELIVERY || target == DeliveryStatus.DELIVERED;
            case OUT_FOR_DELIVERY -> target == DeliveryStatus.DELIVERED || target == DeliveryStatus.FAILED;
            case DELIVERED, FAILED, CANCELLED -> false;
        };
        if (!valid) {
            throw new BusinessRuleException("Invalid delivery status transition from " + current + " to " + target);
        }
    }
}
