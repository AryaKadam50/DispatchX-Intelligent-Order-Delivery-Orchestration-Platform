package com.dispatchx.store.entity;

import com.dispatchx.common.entity.AuditedEntity;
import jakarta.persistence.*;

@Entity
@Table(name = "stores")
public class Store extends AuditedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 140)
    private String name;

    @Column(nullable = false, length = 80)
    private String zone;

    @Column(nullable = false, length = 300)
    private String address;

    @Column(nullable = false)
    private Double latitude;

    @Column(nullable = false)
    private Double longitude;

    @Column(name = "avg_prep_time_minutes", nullable = false)
    private Integer avgPrepTimeMinutes = 10;

    @Column(nullable = false)
    private boolean active = true;

    protected Store() {
    }

    public Store(String name, String zone, String address, Double latitude, Double longitude, Integer avgPrepTimeMinutes) {
        this.name = name;
        this.zone = zone;
        this.address = address;
        this.latitude = latitude;
        this.longitude = longitude;
        this.avgPrepTimeMinutes = avgPrepTimeMinutes;
        this.active = true;
    }

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getZone() {
        return zone;
    }

    public void setZone(String zone) {
        this.zone = zone;
    }

    public String getAddress() {
        return address;
    }

    public void setAddress(String address) {
        this.address = address;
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

    public Integer getAvgPrepTimeMinutes() {
        return avgPrepTimeMinutes;
    }

    public void setAvgPrepTimeMinutes(Integer avgPrepTimeMinutes) {
        this.avgPrepTimeMinutes = avgPrepTimeMinutes;
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }
}
