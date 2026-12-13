package com.dispatchx.eta.service;

import com.dispatchx.common.exception.ResourceNotFoundException;
import com.dispatchx.common.observability.DispatchXMetrics;
import com.dispatchx.delivery.entity.Delivery;
import com.dispatchx.delivery.entity.DeliveryPartner;
import com.dispatchx.delivery.repository.DeliveryRepository;
import com.dispatchx.delivery.service.HaversineCalculator;
import com.dispatchx.eta.client.EtaPredictionClient;
import com.dispatchx.eta.client.EtaPredictionClient.InvalidMlResponseException;
import com.dispatchx.eta.dto.EtaAnalyticsResponse;
import com.dispatchx.eta.dto.EtaAnalyticsResponse.ComparisonPoint;
import com.dispatchx.eta.dto.EtaPredictionResponse;
import com.dispatchx.eta.dto.MlEtaRequest;
import com.dispatchx.eta.dto.MlEtaResponse;
import com.dispatchx.eta.entity.EtaPrediction;
import com.dispatchx.eta.entity.PredictionSource;
import com.dispatchx.eta.repository.EtaPredictionRepository;
import com.dispatchx.order.entity.Order;
import com.dispatchx.order.repository.OrderRepository;
import com.dispatchx.store.entity.Store;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.SocketTimeoutException;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.*;

@Service
public class EtaPredictionService {

    private static final Logger log = LoggerFactory.getLogger(EtaPredictionService.class);
    private static final String FALLBACK_VERSION = "rule-fallback-v1";

    private final EtaPredictionClient etaClient;
    private final EtaPredictionRepository etaRepository;
    private final OrderRepository orderRepository;
    private final DeliveryRepository deliveryRepository;
    private final DispatchXMetrics metrics;

    public EtaPredictionService(
            EtaPredictionClient etaClient,
            EtaPredictionRepository etaRepository,
            OrderRepository orderRepository,
            DeliveryRepository deliveryRepository
    ) {
        this(etaClient, etaRepository, orderRepository, deliveryRepository, DispatchXMetrics.noop());
    }

    @Autowired
    public EtaPredictionService(
            EtaPredictionClient etaClient,
            EtaPredictionRepository etaRepository,
            OrderRepository orderRepository,
            DeliveryRepository deliveryRepository,
            DispatchXMetrics metrics
    ) {
        this.etaClient = etaClient;
        this.etaRepository = etaRepository;
        this.orderRepository = orderRepository;
        this.deliveryRepository = deliveryRepository;
        this.metrics = metrics;
    }

    @Transactional
    public EtaPrediction predictAndSaveForAssignment(Order order, DeliveryPartner partner) {
        Store store = order.getStore();
        double partnerToStoreKm = HaversineCalculator.distanceKm(
                partner.getLatitude(), partner.getLongitude(),
                store.getLatitude(), store.getLongitude());
        double storeToCustomerKm = (order.getDeliveryLatitude() != null && order.getDeliveryLongitude() != null)
                ? HaversineCalculator.distanceKm(
                        store.getLatitude(), store.getLongitude(),
                        order.getDeliveryLatitude(), order.getDeliveryLongitude())
                : 2.0;

        double totalDistanceKm = Math.max(0.3, Math.round((partnerToStoreKm + storeToCustomerKm) * 1000.0) / 1000.0);
        double prepTime = store.getAvgPrepTimeMinutes();
        int activeCount = partner.getActiveDeliveriesCount();
        double workloadRatio = Math.min(1.0, Math.round(((double) activeCount / partner.getMaxActiveDeliveries()) * 10000.0) / 10000.0);

        ZonedDateTime nowUtc = ZonedDateTime.now(ZoneOffset.UTC);
        int hourOfDay = nowUtc.getHour();
        int dayOfWeek = nowUtc.getDayOfWeek().getValue() - 1;

        double elapsedSinceOrder = order.getCreatedAt() != null
                ? Math.max(0.0, Duration.between(order.getCreatedAt(), Instant.now()).toSeconds() / 60.0)
                : 0.0;
        double prepDelayMinutes = Math.round(Math.max(0.0, elapsedSinceOrder - prepTime) * 100.0) / 100.0;

        MlEtaRequest mlRequest = new MlEtaRequest(
                order.getId(),
                totalDistanceKm,
                prepTime,
                workloadRatio,
                activeCount,
                hourOfDay,
                dayOfWeek,
                partner.getAvgDeliveryTimeMinutes(),
                prepDelayMinutes
        );

        double predictedMinutes;
        PredictionSource source;
        String modelVersion;
        String status;
        long mlStart = System.nanoTime();

        try {
            MlEtaResponse mlResponse = etaClient.predict(mlRequest);
            metrics.recordEtaClientLatency("ml_success", System.nanoTime() - mlStart);
            predictedMinutes = Math.round(mlResponse.predictedDurationMinutes() * 100.0) / 100.0;
            source = PredictionSource.ML_SERVICE;
            modelVersion = mlResponse.modelVersion();
            status = mlResponse.predictionStatus();
            log.info("ML ETA predicted order={} duration={}m model={}",
                    order.getOrderNumber(), predictedMinutes, modelVersion);
        } catch (InvalidMlResponseException ex) {
            metrics.recordEtaClientLatency("invalid_response", System.nanoTime() - mlStart);
            predictedMinutes = computeRuleBasedFallback(mlRequest);
            source = PredictionSource.RULE_BASED_FALLBACK;
            modelVersion = FALLBACK_VERSION;
            status = "FALLBACK_INVALID_RESPONSE";
            log.warn("Invalid ML ETA response for order={} ({}); using rule-based fallback={}m",
                    order.getOrderNumber(), ex.getMessage(), predictedMinutes);
        } catch (Exception ex) {
            boolean timedOut = isTimeout(ex);
            metrics.recordEtaClientLatency(timedOut ? "timeout" : "unavailable", System.nanoTime() - mlStart);
            predictedMinutes = computeRuleBasedFallback(mlRequest);
            source = PredictionSource.RULE_BASED_FALLBACK;
            modelVersion = FALLBACK_VERSION;
            status = timedOut ? "FALLBACK_TIMEOUT" : "FALLBACK_UNAVAILABLE";
            log.warn("ML ETA service unavailable for order={} ({}); using rule-based fallback={}m",
                    order.getOrderNumber(), ex.getMessage(), predictedMinutes);
        }

        metrics.recordEtaPrediction(source.name(), status, predictedMinutes);

        Instant estimatedArrival = Instant.now().plusSeconds(Math.round(predictedMinutes * 60.0));
        EtaPrediction entity = new EtaPrediction(
                order,
                partner,
                totalDistanceKm,
                prepTime,
                workloadRatio,
                activeCount,
                hourOfDay,
                dayOfWeek,
                partner.getAvgDeliveryTimeMinutes(),
                prepDelayMinutes,
                predictedMinutes,
                estimatedArrival,
                source,
                modelVersion,
                status
        );
        return etaRepository.save(entity);
    }

    @Transactional
    public EtaPredictionResponse recalculateForOrder(Long orderId) {
        Order order = orderRepository.findDetailedById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found with id: " + orderId));
        Delivery delivery = deliveryRepository.findByOrderId(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("No delivery assigned yet for order: " + orderId));
        return EtaPredictionResponse.from(predictAndSaveForAssignment(order, delivery.getDeliveryPartner()));
    }

    @Transactional
    public void recordActualDeliveryDuration(Order order, Instant deliveredAt) {
        Optional<EtaPrediction> latestOpt = etaRepository.findFirstByOrderIdOrderByCreatedAtDescIdDesc(order.getId());
        if (latestOpt.isEmpty() || order.getCreatedAt() == null) {
            return;
        }
        EtaPrediction latest = latestOpt.get();
        if (latest.getActualDurationMinutes() != null) {
            return;
        }

        // Align actual measurement start with prediction time (rider assignment) when delivery exists.
        Instant startTimestamp = deliveryRepository.findByOrderId(order.getId())
                .map(Delivery::getAssignedAt)
                .orElse(order.getCreatedAt());

        double actualMinutes = Math.max(1.0, Duration.between(startTimestamp, deliveredAt).toSeconds() / 60.0);
        latest.recordActualMeasurement(actualMinutes);
        etaRepository.save(latest);
        if (latest.getAbsoluteErrorMinutes() != null) {
            metrics.recordEtaActualError(latest.getPredictionSource().name(), latest.getAbsoluteErrorMinutes());
        }
    }

    @Transactional(readOnly = true)
    public Optional<EtaPredictionResponse> getLatestEtaForOrder(Long orderId) {
        return etaRepository.findFirstByOrderIdOrderByCreatedAtDescIdDesc(orderId)
                .map(EtaPredictionResponse::from);
    }

    @Transactional(readOnly = true)
    public Map<Long, EtaPredictionResponse> getLatestEtaMapForOrders(Collection<Long> orderIds) {
        if (orderIds == null || orderIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, EtaPredictionResponse> result = new HashMap<>();
        for (EtaPrediction pred : etaRepository.findByOrderIdInOrderByCreatedAtDescIdDesc(orderIds)) {
            result.putIfAbsent(pred.getOrder().getId(), EtaPredictionResponse.from(pred));
        }
        return result;
    }

    @Transactional(readOnly = true)
    public Map<Long, EtaPrediction> getLatestEtaEntitiesForOrders(Collection<Long> orderIds) {
        if (orderIds == null || orderIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, EtaPrediction> result = new HashMap<>();
        for (EtaPrediction pred : etaRepository.findByOrderIdInOrderByCreatedAtDescIdDesc(orderIds)) {
            result.putIfAbsent(pred.getOrder().getId(), pred);
        }
        return result;
    }

    @Transactional(readOnly = true)
    public List<EtaPredictionResponse> getPredictionHistoryForOrder(Long orderId) {
        return etaRepository.findByOrderIdOrderByCreatedAtDescIdDesc(orderId).stream()
                .map(EtaPredictionResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public EtaAnalyticsResponse getEtaAnalytics() {
        long total = etaRepository.count();
        long mlCount = etaRepository.countByPredictionSource(PredictionSource.ML_SERVICE);
        long fallbackCount = etaRepository.countByPredictionSource(PredictionSource.RULE_BASED_FALLBACK);

        List<EtaPrediction> completed = etaRepository.findByActualDurationMinutesIsNotNullOrderByCreatedAtDesc();
        Double mae = null;
        Double avgSignedError = null;
        if (!completed.isEmpty()) {
            double absSum = completed.stream().mapToDouble(EtaPrediction::getAbsoluteErrorMinutes).sum();
            double signedSum = completed.stream().mapToDouble(EtaPrediction::getPredictionErrorMinutes).sum();
            mae = Math.round((absSum / completed.size()) * 100.0) / 100.0;
            avgSignedError = Math.round((signedSum / completed.size()) * 100.0) / 100.0;
        }

        List<ComparisonPoint> points = completed.stream()
                .limit(30)
                .map(p -> new ComparisonPoint(
                        p.getOrder().getId(),
                        p.getOrder().getOrderNumber(),
                        p.getPredictedDurationMinutes(),
                        p.getActualDurationMinutes(),
                        p.getAbsoluteErrorMinutes(),
                        p.getPredictionSource().name()
                ))
                .toList();

        return new EtaAnalyticsResponse(total, completed.size(), mlCount, fallbackCount, mae, avgSignedError, points);
    }

    public double computeRuleBasedFallback(MlEtaRequest req) {
        double peakMultiplier = (req.hourOfDay() >= 18 && req.hourOfDay() <= 21)
                ? 1.25
                : (req.hourOfDay() >= 12 && req.hourOfDay() <= 14 ? 1.15 : 1.0);
        double estimate = (req.distanceKm() * 3.15 * peakMultiplier)
                + (req.storePrepTimeMinutes() * 0.65)
                + (req.activeDeliveriesCount() * 2.15)
                + (req.prepDelayMinutes() * 0.90)
                + (req.partnerAvgDeliveryMinutes() - 16.5) * 0.25;
        return Math.round(Math.max(5.0, estimate) * 100.0) / 100.0;
    }

    private boolean isTimeout(Throwable ex) {
        Throwable cur = ex;
        while (cur != null) {
            if (cur instanceof SocketTimeoutException) {
                return true;
            }
            cur = cur.getCause();
        }
        return false;
    }
}
