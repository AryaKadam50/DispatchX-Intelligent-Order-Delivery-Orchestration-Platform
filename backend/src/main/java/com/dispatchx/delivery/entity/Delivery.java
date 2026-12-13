package com.dispatchx.delivery.entity;

import com.dispatchx.order.entity.Order;
import jakarta.persistence.*;

import java.time.Instant;

@Entity
@Table(name = "deliveries")
public class Delivery {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false, unique = true)
    private Order order;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "delivery_partner_id", nullable = false)
    private DeliveryPartner deliveryPartner;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private DeliveryStatus status = DeliveryStatus.ASSIGNED;

    @Column(name = "distance_km", nullable = false)
    private Double distanceKm;

    @Column(name = "assignment_score", nullable = false)
    private Double assignmentScore;

    @Column(name = "assignment_reason", nullable = false, length = 500)
    private String assignmentReason;

    @Column(name = "estimated_delivery_minutes", nullable = false)
    private Integer estimatedDeliveryMinutes;

    @Column(name = "assigned_at", nullable = false, updatable = false)
    private Instant assignedAt = Instant.now();

    @Column(name = "accepted_at")
    private Instant acceptedAt;

    @Column(name = "picked_up_at")
    private Instant pickedUpAt;

    @Column(name = "delivered_at")
    private Instant deliveredAt;

    @Version
    @Column(nullable = false)
    private Long version = 0L;

    protected Delivery() {
    }

    public Delivery(
            Order order,
            DeliveryPartner deliveryPartner,
            Double distanceKm,
            Double assignmentScore,
            String assignmentReason,
            Integer estimatedDeliveryMinutes
    ) {
        this.order = order;
        this.deliveryPartner = deliveryPartner;
        this.distanceKm = distanceKm;
        this.assignmentScore = assignmentScore;
        this.assignmentReason = assignmentReason;
        this.estimatedDeliveryMinutes = estimatedDeliveryMinutes;
        this.status = DeliveryStatus.ASSIGNED;
        this.assignedAt = Instant.now();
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

    public DeliveryStatus getStatus() {
        return status;
    }

    public void setStatus(DeliveryStatus status) {
        this.status = status;
    }

    public Double getDistanceKm() {
        return distanceKm;
    }

    public Double getAssignmentScore() {
        return assignmentScore;
    }

    public String getAssignmentReason() {
        return assignmentReason;
    }

    public Integer getEstimatedDeliveryMinutes() {
        return estimatedDeliveryMinutes;
    }

    public Instant getAssignedAt() {
        return assignedAt;
    }

    public Instant getAcceptedAt() {
        return acceptedAt;
    }

    public void setAcceptedAt(Instant acceptedAt) {
        this.acceptedAt = acceptedAt;
    }

    public Instant getPickedUpAt() {
        return pickedUpAt;
    }

    public void setPickedUpAt(Instant pickedUpAt) {
        this.pickedUpAt = pickedUpAt;
    }

    public Instant getDeliveredAt() {
        return deliveredAt;
    }

    public void setDeliveredAt(Instant deliveredAt) {
        this.deliveredAt = deliveredAt;
    }

    public Long getVersion() {
        return version;
    }
}
