package com.dispatchx.common.observability;

import com.dispatchx.outbox.entity.OutboxStatus;
import com.dispatchx.outbox.repository.OutboxEventRepository;
import com.dispatchx.payment.entity.PaymentMethod;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Centralized low-cardinality Micrometer metrics for DispatchX business, reliability,
 * and ML inference telemetry. Never attaches PII or high-cardinality IDs to tags.
 */
@Component
public class DispatchXMetrics {

    private final MeterRegistry registry;
    private final OutboxEventRepository outboxEventRepository;
    private final AtomicLong outboxPendingGauge = new AtomicLong(0);
    private final AtomicLong outboxFailedGauge = new AtomicLong(0);
    private final AtomicLong outboxDeadLetterGauge = new AtomicLong(0);

    @Autowired
    public DispatchXMetrics(
            MeterRegistry registry,
            ObjectProvider<OutboxEventRepository> outboxEventRepositoryProvider
    ) {
        this.registry = registry;
        this.outboxEventRepository = outboxEventRepositoryProvider.getIfAvailable();

        Gauge.builder("dispatchx.outbox.pending", outboxPendingGauge, AtomicLong::get)
                .description("Current count of PENDING events in transactional outbox")
                .register(registry);
        Gauge.builder("dispatchx.outbox.failed", outboxFailedGauge, AtomicLong::get)
                .description("Current count of retry-pending FAILED events in transactional outbox")
                .register(registry);
        Gauge.builder("dispatchx.outbox.dead_letter", outboxDeadLetterGauge, AtomicLong::get)
                .description("Current count of DEAD_LETTER events requiring manual intervention")
                .register(registry);
    }

    private DispatchXMetrics(MeterRegistry registry) {
        this.registry = registry;
        this.outboxEventRepository = null;
    }

    public static DispatchXMetrics noop() {
        return new DispatchXMetrics(new SimpleMeterRegistry());
    }

    @Scheduled(fixedDelayString = "${dispatchx.observability.outbox-gauge-interval-ms:10000}")
    public void refreshOutboxGauges() {
        if (outboxEventRepository == null) {
            return;
        }
        try {
            outboxPendingGauge.set(outboxEventRepository.countByStatus(OutboxStatus.PENDING));
            outboxFailedGauge.set(outboxEventRepository.countByStatus(OutboxStatus.FAILED));
            outboxDeadLetterGauge.set(outboxEventRepository.countByStatus(OutboxStatus.DEAD_LETTER));
        } catch (Exception ignored) {
            // Keep last observed gauge values if the DB is transiently unavailable
        }
    }

    public void recordOrderCreated(String zone) {
        Counter.builder("dispatchx.orders.placed")
                .description("Total orders placed after inventory reservation")
                .tag("zone", normalizeTag(zone))
                .register(registry)
                .increment();
    }

    public void recordPaymentOutcome(PaymentMethod method, boolean succeeded) {
        String methodTag = method != null ? method.name().toLowerCase(Locale.ROOT) : "unknown";
        Counter.builder("dispatchx.payments.total")
                .description("Simulated payment outcomes by method and status")
                .tag("method", methodTag)
                .tag("outcome", succeeded ? "succeeded" : "failed")
                .register(registry)
                .increment();
    }

    public void recordInventoryReservationFailure(String reason) {
        Counter.builder("dispatchx.inventory.reservation.failures")
                .description("Inventory reservation failures during checkout")
                .tag("reason", normalizeTag(reason))
                .register(registry)
                .increment();
    }

    public void recordDeliveryAssigned(String zone, String etaSource) {
        Counter.builder("dispatchx.delivery.assignments")
                .description("Successful delivery partner assignments")
                .tag("zone", normalizeTag(zone))
                .tag("eta_source", normalizeTag(etaSource))
                .register(registry)
                .increment();
    }

    public void recordDeliveryCompleted(String zone) {
        Counter.builder("dispatchx.delivery.completed")
                .description("Deliveries marked as DELIVERED")
                .tag("zone", normalizeTag(zone))
                .register(registry)
                .increment();
    }

    public void recordEtaPrediction(String source, String status, double durationMinutes) {
        String sourceTag = normalizeTag(source);
        Counter.builder("dispatchx.eta.predictions")
                .description("Delivery ETA predictions by source and status")
                .tag("source", sourceTag)
                .tag("status", normalizeTag(status))
                .register(registry)
                .increment();

        DistributionSummary.builder("dispatchx.eta.prediction.duration.minutes")
                .description("Predicted delivery duration distribution in minutes")
                .tag("source", sourceTag)
                .publishPercentiles(0.5, 0.95)
                .register(registry)
                .record(Math.max(0.0, durationMinutes));
    }

    public void recordEtaActualError(String source, double absoluteErrorMinutes) {
        DistributionSummary.builder("dispatchx.eta.prediction.error.minutes")
                .description("Absolute ETA prediction error measured upon delivery completion")
                .tag("source", normalizeTag(source))
                .publishPercentiles(0.5, 0.95)
                .register(registry)
                .record(Math.max(0.0, absoluteErrorMinutes));
    }

    public void recordEtaClientLatency(String outcome, long durationNanos) {
        Timer.builder("dispatchx.eta.client.latency")
                .description("Latency of Python FastAPI ML ETA prediction requests")
                .tag("outcome", normalizeTag(outcome))
                .publishPercentileHistogram(true)
                .publishPercentiles(0.5, 0.95, 0.99)
                .minimumExpectedValue(Duration.ofMillis(1))
                .maximumExpectedValue(Duration.ofSeconds(5))
                .register(registry)
                .record(Math.max(0L, durationNanos), TimeUnit.NANOSECONDS);
    }

    public void recordCheckoutLatency(String outcome, long durationNanos) {
        Timer.builder("dispatchx.checkout.duration")
                .description("End-to-end checkout workflow duration including reservation and simulated payment")
                .tag("outcome", normalizeTag(outcome))
                .publishPercentileHistogram(true)
                .publishPercentiles(0.5, 0.95, 0.99)
                .minimumExpectedValue(Duration.ofMillis(1))
                .maximumExpectedValue(Duration.ofSeconds(10))
                .register(registry)
                .record(Math.max(0L, durationNanos), TimeUnit.NANOSECONDS);
    }

    public void recordOutboxRetry() {
        Counter.builder("dispatchx.outbox.retries")
                .description("Outbox event publication failures scheduled for retry")
                .register(registry)
                .increment();
    }

    public void recordOutboxDeadLetter() {
        Counter.builder("dispatchx.outbox.dead_letter.events")
                .description("Outbox events moved to DEAD_LETTER after exhausting retries")
                .register(registry)
                .increment();
    }

    public void recordAiRequest(String responseMode) {
        Counter.builder("dispatchx.ai.requests")
                .description("Admin AI Operations Assistant requests by response mode")
                .tag("mode", normalizeTag(responseMode))
                .register(registry)
                .increment();
    }

    public void recordIdempotencyOutcome(String outcome) {
        Counter.builder("dispatchx.idempotency.events")
                .description("Idempotency-Key evaluation outcomes on checkout")
                .tag("outcome", normalizeTag(outcome))
                .register(registry)
                .increment();
    }

    private String normalizeTag(String raw) {
        if (raw == null || raw.isBlank()) {
            return "unknown";
        }
        String sanitized = raw.trim().replaceAll("[^A-Za-z0-9_-]", "_").toLowerCase(Locale.ROOT);
        if (sanitized.isBlank()) {
            return "unknown";
        }
        return sanitized.length() > 32 ? sanitized.substring(0, 32) : sanitized;
    }
}
