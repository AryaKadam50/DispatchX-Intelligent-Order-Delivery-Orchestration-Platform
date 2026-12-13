package com.dispatchx.delivery.service;

import com.dispatchx.delivery.entity.DeliveryPartner;
import com.dispatchx.order.entity.Order;
import com.dispatchx.store.entity.Store;
import com.dispatchx.user.entity.Role;
import com.dispatchx.user.entity.User;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class HaversineAndScoringTest {

    @Test
    void calculatesAccurateHaversineDistances() {
        double samePoint = HaversineCalculator.distanceKm(19.0544, 72.8322, 19.0544, 72.8322);
        assertThat(samePoint).isZero();

        // Bandra West to Lower Parel (~6.3 km)
        double bandraToLowerParel = HaversineCalculator.distanceKm(19.0544, 72.8322, 18.9977, 72.8273);
        assertThat(bandraToLowerParel).isCloseTo(6.32, within(0.25));
    }

    @Test
    void prefersCloserAndLessLoadedPartnerDeterministically() {
        DeliveryAssignmentService service = new DeliveryAssignmentService(null, null, null, null, null, 0.50, 0.30, 0.20);

        Store store = new Store("Bandra Hub", "Bandra", "Hill Road", 19.0544, 72.8322, 8);
        Order order = new Order(
                "DX-TEST-1", null, store,
                new BigDecimal("200.00"), new BigDecimal("25.00"), new BigDecimal("225.00"),
                "Pali Hill", "Bandra", 19.0607, 72.8295);

        User u1 = new User("r1@dx.io", "h", "Rider Close Free", "111", Role.DELIVERY_PARTNER);
        DeliveryPartner p1 = new DeliveryPartner(u1, "Bandra", 19.0550, 72.8325);
        ReflectionTestUtils.setField(p1, "id", 1L);
        p1.setActiveDeliveriesCount(0);
        p1.setMaxActiveDeliveries(3);
        p1.setAvgDeliveryTimeMinutes(14.0);

        User u2 = new User("r2@dx.io", "h", "Rider Far Busy", "222", Role.DELIVERY_PARTNER);
        DeliveryPartner p2 = new DeliveryPartner(u2, "Bandra", 19.0900, 72.8500);
        ReflectionTestUtils.setField(p2, "id", 2L);
        p2.setActiveDeliveriesCount(2);
        p2.setMaxActiveDeliveries(3);
        p2.setAvgDeliveryTimeMinutes(22.0);

        var ranked = service.scoreCandidates(store, order, List.of(p2, p1));
        assertThat(ranked).hasSize(2);
        assertThat(ranked.get(0).partner().getId()).isEqualTo(1L);
        assertThat(ranked.get(0).totalScore()).isLessThan(ranked.get(1).totalScore());
    }
}
