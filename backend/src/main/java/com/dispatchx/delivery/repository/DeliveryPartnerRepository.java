package com.dispatchx.delivery.repository;

import com.dispatchx.delivery.entity.AvailabilityStatus;
import com.dispatchx.delivery.entity.DeliveryPartner;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface DeliveryPartnerRepository extends JpaRepository<DeliveryPartner, Long> {
    Optional<DeliveryPartner> findByUserId(Long userId);
    List<DeliveryPartner> findByZoneIgnoreCaseAndAvailabilityStatus(String zone, AvailabilityStatus status);
}
