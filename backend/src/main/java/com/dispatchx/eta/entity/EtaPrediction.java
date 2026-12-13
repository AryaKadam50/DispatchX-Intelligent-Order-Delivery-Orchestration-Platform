package com.dispatchx.eta.entity;

import com.dispatchx.delivery.entity.DeliveryPartner;
import com.dispatchx.order.entity.Order;
import jakarta.persistence.*;

import java.time.Instant;

@Entity
@Table(name = "eta_predictions")
public class EtaPrediction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false)
    private Order order;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "delivery_partner_id")
    private DeliveryPartner deliveryPartner;

    @Column(name = "distance_km", nullable = false)
    private Double distanceKm;

    @Column(name = "store_prep_time_minutes", nullable = false)
    private Double storePrepTimeMinutes;

    @Column(name = "partner_workload_ratio", nullable = false)
    private Double partnerWorkloadRatio;

    @Column(name = "active_deliveries_count", nullable = false)
    private Integer activeDeliveriesCount;

    @Column(name = "hour_of_day", nullable = false)
    private Integer hourOfDay;

    @Column(name = "day_of_week", nullable = false)
    private Integer dayOfWeek;

    @Column(name = "partner_avg_delivery_minutes", nullable = false)
    private Double partnerAvgDeliveryMinutes;

    @Column(name = "prep_delay_minutes", nullable = false)
    private Double prepDelayMinutes = 0.0;

    @Column(name = "predicted_duration_minutes", nullable = false)
    private Double predictedDurationMinutes;

    @Column(name = "estimated_arrival_at", nullable = false)
    private Instant estimatedArrivalAt;

    @Column(name = "actual_duration_minutes")
    private Double actualDurationMinutes;

    @Column(name = "prediction_error_minutes")
    private Double predictionErrorMinutes;

    @Column(name = "absolute_error_minutes")
    private Double absoluteErrorMinutes;

    @Enumerated(EnumType.STRING)
    @Column(name = "prediction_source", nullable = false, length = 30)
    private PredictionSource predictionSource;

    @Column(name = "model_version", nullable = false, length = 60)
    private String modelVersion;

    @Column(name = "prediction_status", nullable = false, length = 40)
    private String predictionStatus;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    protected EtaPrediction() {
    }

    public EtaPrediction(
            Order order,
            DeliveryPartner deliveryPartner,
            Double distanceKm,
            Double storePrepTimeMinutes,
            Double partnerWorkloadRatio,
            Integer activeDeliveriesCount,
            Integer hourOfDay,
            Integer dayOfWeek,
            Double partnerAvgDeliveryMinutes,
            Double prepDelayMinutes,
            Double predictedDurationMinutes,
            Instant estimatedArrivalAt,
            PredictionSource predictionSource,
            String modelVersion,
            String predictionStatus
    ) {
        this.order = order;
        this.deliveryPartner = deliveryPartner;
        this.distanceKm = distanceKm;
        this.storePrepTimeMinutes = storePrepTimeMinutes;
        this.partnerWorkloadRatio = partnerWorkloadRatio;
        this.activeDeliveriesCount = activeDeliveriesCount;
        this.hourOfDay = hourOfDay;
        this.dayOfWeek = dayOfWeek;
        this.partnerAvgDeliveryMinutes = partnerAvgDeliveryMinutes;
        this.prepDelayMinutes = prepDelayMinutes;
        this.predictedDurationMinutes = predictedDurationMinutes;
        this.estimatedArrivalAt = estimatedArrivalAt;
        this.predictionSource = predictionSource;
        this.modelVersion = modelVersion;
        this.predictionStatus = predictionStatus;
        this.createdAt = Instant.now();
    }

    public void recordActualMeasurement(double actualMinutes) {
        double roundedActual = Math.round(actualMinutes * 100.0) / 100.0;
        double signedError = Math.round((roundedActual - this.predictedDurationMinutes) * 100.0) / 100.0;
        double absError = Math.round(Math.abs(signedError) * 100.0) / 100.0;
        this.actualDurationMinutes = roundedActual;
        this.predictionErrorMinutes = signedError;
        this.absoluteErrorMinutes = absError;
    }

    public Long getId() {
        return id;
    }

    public Order getOrder() {
        return order;
    }

    public DeliveryPartner getDeliveryPartner() {
        return deliveryPartner;
    }

    public Double getDistanceKm() {
        return distanceKm;
    }

    public Double getStorePrepTimeMinutes() {
        return storePrepTimeMinutes;
    }

    public Double getPartnerWorkloadRatio() {
        return partnerWorkloadRatio;
    }

    public Integer getActiveDeliveriesCount() {
        return activeDeliveriesCount;
    }

    public Integer getHourOfDay() {
        return hourOfDay;
    }

    public Integer getDayOfWeek() {
        return dayOfWeek;
    }

    public Double getPartnerAvgDeliveryMinutes() {
        return partnerAvgDeliveryMinutes;
    }

    public Double getPrepDelayMinutes() {
        return prepDelayMinutes;
    }

    public Double getPredictedDurationMinutes() {
        return predictedDurationMinutes;
    }

    public Instant getEstimatedArrivalAt() {
        return estimatedArrivalAt;
    }

    public Double getActualDurationMinutes() {
        return actualDurationMinutes;
    }

    public Double getPredictionErrorMinutes() {
        return predictionErrorMinutes;
    }

    public Double getAbsoluteErrorMinutes() {
        return absoluteErrorMinutes;
    }

    public PredictionSource getPredictionSource() {
        return predictionSource;
    }

    public String getModelVersion() {
        return modelVersion;
    }

    public String getPredictionStatus() {
        return predictionStatus;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
