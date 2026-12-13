package com.dispatchx.delivery.repository;

import com.dispatchx.delivery.entity.AvailabilityStatus;
import com.dispatchx.delivery.entity.DeliveryPartner;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface DeliveryPartnerRepository extends JpaRepository<DeliveryPartner, Long> {

    @EntityGraph(attributePaths = {"user"})
    Optional<DeliveryPartner> findByUserId(Long userId);

    List<DeliveryPartner> findByZoneIgnoreCaseAndAvailabilityStatus(String zone, AvailabilityStatus status);

    @Query("""
            SELECT dp FROM DeliveryPartner dp
            JOIN FETCH dp.user u
            WHERE dp.availabilityStatus = 'AVAILABLE'
              AND dp.activeDeliveriesCount < dp.maxActiveDeliveries
              AND u.active = true
            ORDER BY dp.id ASC
            """)
    List<DeliveryPartner> findAllEligiblePartners();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT dp FROM DeliveryPartner dp JOIN FETCH dp.user WHERE dp.id = :partnerId")
    Optional<DeliveryPartner> findByIdForUpdate(@Param("partnerId") Long partnerId);

    @EntityGraph(attributePaths = {"user"})
    List<DeliveryPartner> findAllByOrderByIdAsc();

    long countByAvailabilityStatus(AvailabilityStatus status);
}
