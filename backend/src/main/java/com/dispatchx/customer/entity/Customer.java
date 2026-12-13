package com.dispatchx.customer.entity;

import com.dispatchx.common.entity.AuditedEntity;
import com.dispatchx.user.entity.User;
import jakarta.persistence.*;

@Entity
@Table(name = "customers")
public class Customer extends AuditedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, unique = true)
    private User user;

    @Column(name = "default_address", length = 300)
    private String defaultAddress;

    @Column(length = 80)
    private String zone;

    private Double latitude;

    private Double longitude;

    protected Customer() {
    }

    public Customer(User user, String defaultAddress, String zone, Double latitude, Double longitude) {
        this.user = user;
        this.defaultAddress = defaultAddress;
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

    public String getDefaultAddress() {
        return defaultAddress;
    }

    public void setDefaultAddress(String defaultAddress) {
        this.defaultAddress = defaultAddress;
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
}
