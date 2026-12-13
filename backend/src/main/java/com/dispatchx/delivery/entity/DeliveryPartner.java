package com.dispatchx.delivery.entity;

import com.dispatchx.common.entity.AuditedEntity;
import com.dispatchx.user.entity.User;
import jakarta.persistence.*;

@Entity
@Table(name = "delivery_partners")
public class DeliveryPartner extends AuditedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, unique = true)
    private User user;

    @Column(nullable = false, length = 80)
    private String zone;

    @Column(nullable = false)
    private Double latitude;

    @Column(nullable = false)
    private Double longitude;

    @Enumerated(EnumType.STRING)
    @Column(name = "availability_status", nullable = false, length = 30)
    private AvailabilityStatus availabilityStatus = AvailabilityStatus.AVAILABLE;

    @Column(name = "active_deliveries_count", nullable = false)
    private Integer activeDeliveriesCount = 0;

    @Column(name = "max_active_deliveries", nullable = false)
    private Integer maxActiveDeliveries = 3;

    @Column(name = "avg_delivery_time_minutes", nullable = false)
    private Double avgDeliveryTimeMinutes = 18.0;

    @Column(nullable = false)
    private Double rating = 4.8;

    @Column(name = "vehicle_type", nullable = false, length = 40)
    private String vehicleType = "EV_SCOOTER";

    @Version
    @Column(nullable = false)
    private Long version = 0L;

    protected DeliveryPartner() {
    }

    public DeliveryPartner(User user, String zone, Double latitude, Double longitude) {
        this.user = user;
        this.zone = zone;
        this.latitude = latitude;
        this.longitude = longitude;
    }

    public Long getId() {
        return id;
    }

    public User getUser() {
        return user;
    }

    public String getZone() {
        return zone;
    }

    public void setZone(String zone) {
        this.zone = zone;
    }

    public Double getLatitude() {
        return latitude;
    }

    public void setLatitude(Double latitude) {
        this.latitude = latitude;
    }

    public Double getLongitude() {
        return longitude;
    }

    public void setLongitude(Double longitude) {
        this.longitude = longitude;
    }

    public AvailabilityStatus getAvailabilityStatus() {
        return availabilityStatus;
    }

    public void setAvailabilityStatus(AvailabilityStatus availabilityStatus) {
        this.availabilityStatus = availabilityStatus;
    }

    public Integer getActiveDeliveriesCount() {
        return activeDeliveriesCount;
    }

    public void setActiveDeliveriesCount(Integer activeDeliveriesCount) {
        this.activeDeliveriesCount = activeDeliveriesCount;
    }

    public Integer getMaxActiveDeliveries() {
        return maxActiveDeliveries;
    }

    public void setMaxActiveDeliveries(Integer maxActiveDeliveries) {
        this.maxActiveDeliveries = maxActiveDeliveries;
    }

    public Double getAvgDeliveryTimeMinutes() {
        return avgDeliveryTimeMinutes;
    }

    public void setAvgDeliveryTimeMinutes(Double avgDeliveryTimeMinutes) {
        this.avgDeliveryTimeMinutes = avgDeliveryTimeMinutes;
    }

    public Double getRating() {
        return rating;
    }

    public void setRating(Double rating) {
        this.rating = rating;
    }

    public String getVehicleType() {
        return vehicleType;
    }

    public void setVehicleType(String vehicleType) {
        this.vehicleType = vehicleType;
    }

    public Long getVersion() {
        return version;
    }
}
