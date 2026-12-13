package com.dispatchx.ai.tools;

import com.dispatchx.delivery.entity.AvailabilityStatus;
import com.dispatchx.delivery.entity.Delivery;
import com.dispatchx.delivery.entity.DeliveryPartner;
import com.dispatchx.delivery.repository.DeliveryPartnerRepository;
import com.dispatchx.delivery.repository.DeliveryRepository;
import com.dispatchx.eta.dto.EtaAnalyticsResponse;
import com.dispatchx.eta.dto.EtaPredictionResponse;
import com.dispatchx.eta.entity.EtaPrediction;
import com.dispatchx.eta.repository.EtaPredictionRepository;
import com.dispatchx.eta.service.EtaPredictionService;
import com.dispatchx.order.entity.Order;
import com.dispatchx.order.entity.OrderStatus;
import com.dispatchx.order.repository.OrderRepository;
import com.dispatchx.payment.entity.Payment;
import com.dispatchx.payment.entity.PaymentStatus;
import com.dispatchx.payment.repository.PaymentRepository;
import com.dispatchx.store.entity.Store;
import com.dispatchx.store.repository.StoreRepository;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.*;

@Component
public class OperationsAssistantTools {

    private static final Set<OrderStatus> ACTIVE_STATUSES = EnumSet.of(
            OrderStatus.CREATED,
            OrderStatus.INVENTORY_RESERVED,
            OrderStatus.PAYMENT_CONFIRMED,
            OrderStatus.PREPARING,
            OrderStatus.READY_FOR_PICKUP,
            OrderStatus.OUT_FOR_DELIVERY
    );

    private static final ThreadLocal<List<String>> INVOKED_TOOLS = ThreadLocal.withInitial(ArrayList::new);

    private final OrderRepository orderRepository;
    private final DeliveryRepository deliveryRepository;
    private final DeliveryPartnerRepository partnerRepository;
    private final StoreRepository storeRepository;
    private final PaymentRepository paymentRepository;
    private final EtaPredictionRepository etaRepository;
    private final EtaPredictionService etaPredictionService;

    public OperationsAssistantTools(
            OrderRepository orderRepository,
            DeliveryRepository deliveryRepository,
            DeliveryPartnerRepository partnerRepository,
            StoreRepository storeRepository,
            PaymentRepository paymentRepository,
            EtaPredictionRepository etaRepository,
            EtaPredictionService etaPredictionService
    ) {
        this.orderRepository = orderRepository;
        this.deliveryRepository = deliveryRepository;
        this.partnerRepository = partnerRepository;
        this.storeRepository = storeRepository;
        this.paymentRepository = paymentRepository;
        this.etaRepository = etaRepository;
        this.etaPredictionService = etaPredictionService;
    }

    public void beginTracking() {
        INVOKED_TOOLS.get().clear();
    }

    public List<String> finishTracking() {
        List<String> list = new ArrayList<>(INVOKED_TOOLS.get());
        INVOKED_TOOLS.remove();
        return list;
    }

    private void recordTool(String name) {
        List<String> list = INVOKED_TOOLS.get();
        if (!list.contains(name)) {
            list.add(name);
        }
    }

    @Tool(description = "Get factual details for a specific order ID including status, store, items count, payment status, and age in minutes.")
    @Transactional(readOnly = true)
    public Map<String, Object> getOrderDetails(
            @ToolParam(description = "Positive numeric order ID") Long orderId
    ) {
        recordTool("getOrderDetails");
        if (orderId == null || orderId <= 0) {
            return Map.of("error", "Invalid orderId. Must be a positive integer.");
        }
        Optional<Order> opt = orderRepository.findDetailedById(orderId);
        if (opt.isEmpty()) {
            return Map.of("found", false, "orderId", orderId, "message", "No order found with ID " + orderId);
        }
        Order o = opt.get();
        Payment payment = paymentRepository.findByOrderId(orderId).orElse(null);
        long ageMinutes = Math.max(0, Duration.between(o.getCreatedAt(), Instant.now()).toMinutes());

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("found", true);
        result.put("orderId", o.getId());
        result.put("orderNumber", o.getOrderNumber());
        result.put("status", o.getStatus().name());
        result.put("storeName", o.getStore().getName());
        result.put("storeZone", o.getStore().getZone());
        result.put("storeAvgPrepMinutes", o.getStore().getAvgPrepTimeMinutes());
        result.put("deliveryZone", o.getDeliveryZone());
        result.put("totalAmount", o.getTotalAmount());
        result.put("itemCount", o.getItems().size());
        result.put("ageMinutes", ageMinutes);
        result.put("paymentStatus", payment != null ? payment.getStatus().name() : "NONE");
        result.put("failureReason", o.getFailureReason());
        result.put("createdAt", o.getCreatedAt().toString());
        return result;
    }

    @Tool(description = "Find delayed active orders (pending more than 30 minutes or exceeding predicted ETA), optionally filtered by zone.")
    @Transactional(readOnly = true)
    public Map<String, Object> getDelayedOrders(
            @ToolParam(description = "Optional zone name such as Bandra or Lower Parel; empty for all zones") String zone
    ) {
        recordTool("getDelayedOrders");
        String zoneFilter = sanitizeZone(zone);
        Instant now = Instant.now();

        List<Order> activeOrders = orderRepository.findByStatusIn(ACTIVE_STATUSES).stream()
                .filter(o -> zoneFilter.isEmpty()
                        || o.getDeliveryZone().equalsIgnoreCase(zoneFilter)
                        || o.getStore().getZone().equalsIgnoreCase(zoneFilter))
                .toList();

        Map<Long, EtaPrediction> etaByOrder = etaPredictionService.getLatestEtaEntitiesForOrders(
                activeOrders.stream().map(Order::getId).toList());

        List<Map<String, Object>> delayed = new ArrayList<>();
        for (Order o : activeOrders) {
            long ageMin = Duration.between(o.getCreatedAt(), now).toMinutes();
            EtaPrediction eta = etaByOrder.get(o.getId());
            boolean overdueEta = eta != null && eta.getEstimatedArrivalAt().isBefore(now);
            if (ageMin >= 30 || overdueEta) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("orderId", o.getId());
                row.put("orderNumber", o.getOrderNumber());
                row.put("status", o.getStatus().name());
                row.put("zone", o.getDeliveryZone());
                row.put("storeName", o.getStore().getName());
                row.put("pendingMinutes", ageMin);
                row.put("overduePredictedEta", overdueEta);
                row.put("predictedEtaMinutes", eta != null ? eta.getPredictedDurationMinutes() : null);
                delayed.add(row);
            }
        }
        return Map.of(
                "zoneFilter", zoneFilter.isEmpty() ? "ALL" : zoneFilter,
                "delayedOrderCount", delayed.size(),
                "orders", delayed
        );
    }

    @Tool(description = "Retrieve the latest saved ETA prediction and overdue status for an order ID, clearly distinguishing ML/fallback prediction from actual duration.")
    @Transactional(readOnly = true)
    public Map<String, Object> getOrderETA(
            @ToolParam(description = "Positive numeric order ID") Long orderId
    ) {
        recordTool("getOrderETA");
        if (orderId == null || orderId <= 0) {
            return Map.of("error", "Invalid orderId. Must be a positive integer.");
        }
        Optional<Order> orderOpt = orderRepository.findById(orderId);
        if (orderOpt.isEmpty()) {
            return Map.of("found", false, "orderId", orderId, "message", "No order found with ID " + orderId);
        }
        Optional<EtaPredictionResponse> etaOpt = etaPredictionService.getLatestEtaForOrder(orderId);
        if (etaOpt.isEmpty()) {
            return Map.of(
                    "found", true,
                    "orderId", orderId,
                    "orderStatus", orderOpt.get().getStatus().name(),
                    "etaAvailable", false,
                    "message", "No ETA prediction saved yet (delivery partner has not been assigned)."
            );
        }
        EtaPredictionResponse eta = etaOpt.get();
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("found", true);
        map.put("etaAvailable", true);
        map.put("orderId", orderId);
        map.put("orderNumber", eta.orderNumber());
        map.put("orderStatus", orderOpt.get().getStatus().name());
        map.put("predictedDurationMinutes", eta.predictedDurationMinutes());
        map.put("estimatedArrivalAt", eta.estimatedArrivalAt().toString());
        map.put("predictionSource", eta.predictionSource().name());
        map.put("modelVersion", eta.modelVersion());
        map.put("overdue", eta.overdue());
        map.put("actualDurationMinutes", eta.actualDurationMinutes());
        map.put("absoluteErrorMinutes", eta.absoluteErrorMinutes());
        return map;
    }

    @Tool(description = "List all active orders that have exceeded their predicted estimated arrival time.")
    @Transactional(readOnly = true)
    public Map<String, Object> getOverdueOrders() {
        recordTool("getOverdueOrders");
        Instant now = Instant.now();
        List<Order> activeOrders = orderRepository.findByStatusIn(ACTIVE_STATUSES);
        Map<Long, EtaPrediction> etaByOrder = etaPredictionService.getLatestEtaEntitiesForOrders(
                activeOrders.stream().map(Order::getId).toList());

        List<Map<String, Object>> overdue = new ArrayList<>();
        for (Order o : activeOrders) {
            EtaPrediction eta = etaByOrder.get(o.getId());
            if (eta != null && eta.getEstimatedArrivalAt().isBefore(now)) {
                long overdueMinutes = Duration.between(eta.getEstimatedArrivalAt(), now).toMinutes();
                overdue.add(Map.of(
                        "orderId", o.getId(),
                        "orderNumber", o.getOrderNumber(),
                        "zone", o.getDeliveryZone(),
                        "status", o.getStatus().name(),
                        "predictedMinutes", eta.getPredictedDurationMinutes(),
                        "estimatedArrivalAt", eta.getEstimatedArrivalAt().toString(),
                        "overdueByMinutes", overdueMinutes
                ));
            }
        }
        return Map.of("overdueCount", overdue.size(), "orders", overdue);
    }

    @Tool(description = "Check delivery partner workload, capacity utilization, availability status, and overloaded partners, optionally filtered by zone.")
    @Transactional(readOnly = true)
    public Map<String, Object> getDeliveryPartnerWorkload(
            @ToolParam(description = "Optional zone name; empty for all zones") String zone
    ) {
        recordTool("getDeliveryPartnerWorkload");
        String zoneFilter = sanitizeZone(zone);
        List<DeliveryPartner> partners = partnerRepository.findAllByOrderByIdAsc().stream()
                .filter(p -> zoneFilter.isEmpty() || p.getZone().equalsIgnoreCase(zoneFilter))
                .toList();

        List<Map<String, Object>> details = new ArrayList<>();
        int overloadedCount = 0;
        for (DeliveryPartner p : partners) {
            double util = (double) p.getActiveDeliveriesCount() / p.getMaxActiveDeliveries();
            boolean overloaded = p.getAvailabilityStatus() == AvailabilityStatus.BUSY || util >= 0.66;
            if (overloaded) {
                overloadedCount++;
            }
            details.add(Map.of(
                    "partnerId", p.getId(),
                    "name", p.getUser().getFullName(),
                    "zone", p.getZone(),
                    "availabilityStatus", p.getAvailabilityStatus().name(),
                    "activeDeliveries", p.getActiveDeliveriesCount(),
                    "maxCapacity", p.getMaxActiveDeliveries(),
                    "utilizationPercent", Math.round(util * 100.0),
                    "overloaded", overloaded,
                    "avgDeliveryTimeMinutes", p.getAvgDeliveryTimeMinutes()
            ));
        }
        return Map.of(
                "zoneFilter", zoneFilter.isEmpty() ? "ALL" : zoneFilter,
                "totalPartners", details.size(),
                "overloadedPartners", overloadedCount,
                "partners", details
        );
    }

    @Tool(description = "Get average actual delivery time (from completed deliveries) and partner historical averages, optionally filtered by zone.")
    @Transactional(readOnly = true)
    public Map<String, Object> getAverageDeliveryTime(
            @ToolParam(description = "Optional zone name; empty for all zones") String zone
    ) {
        recordTool("getAverageDeliveryTime");
        String zoneFilter = sanitizeZone(zone);
        List<EtaPrediction> completed = etaRepository.findByActualDurationMinutesIsNotNullOrderByCreatedAtDesc().stream()
                .filter(e -> zoneFilter.isEmpty() || e.getOrder().getDeliveryZone().equalsIgnoreCase(zoneFilter))
                .toList();

        Double actualAvg = completed.isEmpty()
                ? null
                : Math.round(completed.stream().mapToDouble(EtaPrediction::getActualDurationMinutes).average().orElse(0.0) * 100.0) / 100.0;

        List<DeliveryPartner> partners = partnerRepository.findAllByOrderByIdAsc().stream()
                .filter(p -> zoneFilter.isEmpty() || p.getZone().equalsIgnoreCase(zoneFilter))
                .toList();
        Double partnerHistoricalAvg = partners.isEmpty()
                ? null
                : Math.round(partners.stream().mapToDouble(DeliveryPartner::getAvgDeliveryTimeMinutes).average().orElse(0.0) * 100.0) / 100.0;

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("zoneFilter", zoneFilter.isEmpty() ? "ALL" : zoneFilter);
        res.put("completedDeliveriesSampleSize", completed.size());
        res.put("actualAverageDeliveryMinutes", actualAvg);
        res.put("partnerBaselineAverageMinutes", partnerHistoricalAvg);
        return res;
    }

    @Tool(description = "Get order statistics (counts by status, succeeded revenue, failed payments) for an ISO date (YYYY-MM-DD) or 'today'.")
    @Transactional(readOnly = true)
    public Map<String, Object> getOrderStatistics(
            @ToolParam(description = "ISO date YYYY-MM-DD or 'today'") String date
    ) {
        recordTool("getOrderStatistics");
        LocalDate targetDate = LocalDate.now(ZoneOffset.UTC);
        if (date != null && !date.isBlank() && !date.trim().equalsIgnoreCase("today")) {
            try {
                targetDate = LocalDate.parse(date.trim());
            } catch (Exception ex) {
                return Map.of("error", "Invalid date format. Expected YYYY-MM-DD or 'today'.");
            }
        }

        Instant start = targetDate.atStartOfDay().toInstant(ZoneOffset.UTC);
        Instant end = targetDate.plusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC).minusNanos(1);
        List<Order> dayOrders = orderRepository.findByCreatedAtBetween(start, end);

        Map<String, Long> byStatus = new LinkedHashMap<>();
        for (Order o : dayOrders) {
            byStatus.merge(o.getStatus().name(), 1L, Long::sum);
        }

        BigDecimal revenue = BigDecimal.ZERO;
        long failedPayments = 0;
        if (!dayOrders.isEmpty()) {
            List<Payment> payments = paymentRepository.findByOrderIdIn(
                    dayOrders.stream().map(Order::getId).toList());
            for (Payment p : payments) {
                if (p.getStatus() == PaymentStatus.SUCCEEDED) {
                    revenue = revenue.add(p.getAmount());
                } else if (p.getStatus() == PaymentStatus.FAILED) {
                    failedPayments++;
                }
            }
        }

        return Map.of(
                "dateUtc", targetDate.toString(),
                "totalOrders", dayOrders.size(),
                "statusBreakdown", byStatus,
                "succeededRevenue", revenue,
                "failedPaymentsCount", failedPayments
        );
    }

    @Tool(description = "Get delivery partner assignment details, distance, weighted score, and selection explanation for an order ID.")
    @Transactional(readOnly = true)
    public Map<String, Object> getDeliveryAssignmentDetails(
            @ToolParam(description = "Positive numeric order ID") Long orderId
    ) {
        recordTool("getDeliveryAssignmentDetails");
        if (orderId == null || orderId <= 0) {
            return Map.of("error", "Invalid orderId. Must be a positive integer.");
        }
        Optional<Delivery> delOpt = deliveryRepository.findByOrderId(orderId);
        if (delOpt.isEmpty()) {
            return Map.of("found", false, "orderId", orderId, "message", "No delivery partner assigned to order " + orderId);
        }
        Delivery d = delOpt.get();
        return Map.of(
                "found", true,
                "orderId", orderId,
                "orderNumber", d.getOrder().getOrderNumber(),
                "partnerId", d.getDeliveryPartner().getId(),
                "partnerName", d.getDeliveryPartner().getUser().getFullName(),
                "deliveryStatus", d.getStatus().name(),
                "distanceKm", d.getDistanceKm(),
                "assignmentScore", d.getAssignmentScore(),
                "estimatedDeliveryMinutes", d.getEstimatedDeliveryMinutes(),
                "selectionExplanation", d.getAssignmentReason()
        );
    }

    @Tool(description = "Get dark store preparation time metrics and active order queue depth, optionally filtered by zone.")
    @Transactional(readOnly = true)
    public Map<String, Object> getStorePreparationMetrics(
            @ToolParam(description = "Optional zone name; empty for all zones") String zone
    ) {
        recordTool("getStorePreparationMetrics");
        String zoneFilter = sanitizeZone(zone);
        List<Store> stores = storeRepository.findAll().stream()
                .filter(s -> zoneFilter.isEmpty() || s.getZone().equalsIgnoreCase(zoneFilter))
                .toList();

        Map<Long, Long> prepCountsByStore = new HashMap<>();
        for (Order o : orderRepository.findByStatusIn(List.of(OrderStatus.PAYMENT_CONFIRMED, OrderStatus.PREPARING))) {
            prepCountsByStore.merge(o.getStore().getId(), 1L, Long::sum);
        }

        List<Map<String, Object>> metrics = new ArrayList<>();
        for (Store s : stores) {
            metrics.add(Map.of(
                    "storeId", s.getId(),
                    "storeName", s.getName(),
                    "zone", s.getZone(),
                    "active", s.isActive(),
                    "avgPrepTimeMinutes", s.getAvgPrepTimeMinutes(),
                    "activePrepQueueCount", prepCountsByStore.getOrDefault(s.getId(), 0L)
            ));
        }
        metrics.sort((a, b) -> Integer.compare((Integer) b.get("avgPrepTimeMinutes"), (Integer) a.get("avgPrepTimeMinutes")));
        return Map.of("zoneFilter", zoneFilter.isEmpty() ? "ALL" : zoneFilter, "stores", metrics);
    }

    @Tool(description = "Get ETA prediction accuracy analytics including MAE, total predictions, and ML vs fallback breakdown.")
    @Transactional(readOnly = true)
    public Map<String, Object> getETAPredictionAccuracy(
            @ToolParam(description = "Date range label such as 'all' or '7d'") String dateRange
    ) {
        recordTool("getETAPredictionAccuracy");
        EtaAnalyticsResponse analytics = etaPredictionService.getEtaAnalytics();
        Map<String, Object> res = new LinkedHashMap<>();
        res.put("dateRange", dateRange == null || dateRange.isBlank() ? "all" : sanitizeZone(dateRange));
        res.put("totalPredictions", analytics.totalPredictions());
        res.put("completedComparisons", analytics.completedComparisons());
        res.put("mlPredictionsCount", analytics.mlPredictionsCount());
        res.put("fallbackPredictionsCount", analytics.fallbackPredictionsCount());
        res.put("meanAbsoluteErrorMinutes", analytics.meanAbsoluteErrorMinutes());
        res.put("averageSignedErrorMinutes", analytics.averageSignedErrorMinutes());
        return res;
    }

    @Tool(description = "List recent failed payment records with order number and failure reason.")
    @Transactional(readOnly = true)
    public Map<String, Object> getRecentFailedPayments() {
        recordTool("getRecentFailedPayments");
        List<Map<String, Object>> failed = paymentRepository
                .findByStatusOrderByCreatedAtDesc(PaymentStatus.FAILED, PageRequest.of(0, 10))
                .getContent()
                .stream()
                .map(p -> Map.<String, Object>of(
                        "paymentReference", p.getPaymentReference(),
                        "orderId", p.getOrder().getId(),
                        "orderNumber", p.getOrder().getOrderNumber(),
                        "amount", p.getAmount(),
                        "method", p.getMethod().name(),
                        "failureReason", p.getFailureReason() != null ? p.getFailureReason() : "Declined"
                ))
                .toList();
        return Map.of("failedPaymentsCount", failed.size(), "recentFailedPayments", failed);
    }

    private String sanitizeZone(String zone) {
        if (zone == null) {
            return "";
        }
        String cleaned = zone.replaceAll("[^A-Za-z0-9\\s-]", "").trim();
        return cleaned.length() > 60 ? cleaned.substring(0, 60) : cleaned;
    }
}
