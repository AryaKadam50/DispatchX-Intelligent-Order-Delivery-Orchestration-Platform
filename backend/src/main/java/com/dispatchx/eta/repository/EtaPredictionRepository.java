package com.dispatchx.eta.repository;

import com.dispatchx.eta.entity.EtaPrediction;
import com.dispatchx.eta.entity.PredictionSource;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface EtaPredictionRepository extends JpaRepository<EtaPrediction, Long> {

    @EntityGraph(attributePaths = {"order", "deliveryPartner"})
    Optional<EtaPrediction> findFirstByOrderIdOrderByCreatedAtDescIdDesc(Long orderId);

    @EntityGraph(attributePaths = {"order"})
    List<EtaPrediction> findByOrderIdInOrderByCreatedAtDescIdDesc(Collection<Long> orderIds);

    @EntityGraph(attributePaths = {"order"})
    List<EtaPrediction> findByOrderIdOrderByCreatedAtDescIdDesc(Long orderId);

    @EntityGraph(attributePaths = {"order"})
    List<EtaPrediction> findByActualDurationMinutesIsNotNullOrderByCreatedAtDesc();

    long countByPredictionSource(PredictionSource source);
}
