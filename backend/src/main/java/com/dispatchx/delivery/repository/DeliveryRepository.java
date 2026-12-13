package com.dispatchx.delivery.repository;

import com.dispatchx.delivery.entity.Delivery;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface DeliveryRepository extends JpaRepository<Delivery, Long> {

    @EntityGraph(attributePaths = {"order", "order.store", "order.customer", "order.customer.user", "deliveryPartner", "deliveryPartner.user"})
    Optional<Delivery> findByOrderId(Long orderId);

    @EntityGraph(attributePaths = {"order", "order.store", "order.customer", "order.customer.user", "deliveryPartner", "deliveryPartner.user"})
    Optional<Delivery> findDetailedById(Long id);

    @EntityGraph(attributePaths = {"order", "order.store", "deliveryPartner", "deliveryPartner.user"})
    List<Delivery> findByDeliveryPartnerIdOrderByAssignedAtDesc(Long deliveryPartnerId);

    @EntityGraph(attributePaths = {"order", "order.store", "deliveryPartner", "deliveryPartner.user"})
    Page<Delivery> findAllByOrderByAssignedAtDesc(Pageable pageable);
}
