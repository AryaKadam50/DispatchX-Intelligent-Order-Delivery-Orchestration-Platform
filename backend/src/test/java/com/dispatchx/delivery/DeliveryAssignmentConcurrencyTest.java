package com.dispatchx.delivery;

import com.dispatchx.auth.dto.LoginRequest;
import com.dispatchx.cart.dto.AddToCartRequest;
import com.dispatchx.cart.service.CartService;
import com.dispatchx.common.exception.BusinessRuleException;
import com.dispatchx.delivery.dto.UpdateAvailabilityRequest;
import com.dispatchx.delivery.dto.UpdateDeliveryStatusRequest;
import com.dispatchx.delivery.entity.AvailabilityStatus;
import com.dispatchx.delivery.entity.DeliveryPartner;
import com.dispatchx.delivery.entity.DeliveryStatus;
import com.dispatchx.delivery.repository.DeliveryPartnerRepository;
import com.dispatchx.delivery.service.DeliveryAssignmentService;
import com.dispatchx.order.dto.CheckoutRequest;
import com.dispatchx.order.dto.OrderResponse;
import com.dispatchx.order.service.OrderService;
import com.dispatchx.payment.entity.PaymentMethod;
import com.dispatchx.payment.service.SimulatedPaymentGateway.SimulatedOutcome;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class DeliveryAssignmentConcurrencyTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private CartService cartService;

    @Autowired
    private OrderService orderService;

    @Autowired
    private DeliveryAssignmentService assignmentService;

    @Autowired
    private DeliveryPartnerRepository partnerRepository;

    @Test
    void assignsOptimalPartnerAndCompletesDeliveryWorkflow() throws Exception {
        String adminToken = login("admin@dispatchx.io", "DispatchX@123");
        String rider1Token = login("rider1@dispatchx.io", "DispatchX@123");
        String rider2Token = login("rider2@dispatchx.io", "DispatchX@123");

        cartService.addItem(2L, new AddToCartRequest(1L, 1));
        OrderResponse order = orderService.checkout(2L, new CheckoutRequest(
                null, null, null, null, PaymentMethod.UPI, SimulatedOutcome.FORCE_SUCCESS, null));

        // Admin assigns delivery -> Rider 1 (id=1) has 0 active & closer to Bandra store than Rider 2 (1 active)
        MvcResult assignRes = mockMvc.perform(post("/api/v1/admin/orders/" + order.id() + "/assign-delivery")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.partnerId").value(1))
                .andExpect(jsonPath("$.data.assignmentScore").isNumber())
                .andExpect(jsonPath("$.data.assignmentReason").isNotEmpty())
                .andReturn();

        long deliveryId = objectMapper.readTree(assignRes.getResponse().getContentAsString())
                .path("data").path("deliveryId").asLong();

        // Admin can view assignment details
        mockMvc.perform(get("/api/v1/admin/deliveries/order/" + order.id())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.deliveryId").value(deliveryId));

        // Rider 2 cannot update Rider 1's delivery (403 Forbidden)
        mockMvc.perform(patch("/api/v1/delivery/assignments/" + deliveryId + "/status")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + rider2Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new UpdateDeliveryStatusRequest(DeliveryStatus.ACCEPTED))))
                .andExpect(status().isForbidden());

        // Rider 1 accepts -> out for delivery -> delivered
        for (DeliveryStatus status : new DeliveryStatus[]{
                DeliveryStatus.ACCEPTED, DeliveryStatus.OUT_FOR_DELIVERY, DeliveryStatus.DELIVERED
        }) {
            mockMvc.perform(patch("/api/v1/delivery/assignments/" + deliveryId + "/status")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + rider1Token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new UpdateDeliveryStatusRequest(status))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.status").value(status.name()));
        }

        // Order is now DELIVERED and Rider 1 workload returned to 0
        mockMvc.perform(get("/api/v1/admin/orders/" + order.id())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("DELIVERED"));

        assertThat(partnerRepository.findById(1L).orElseThrow().getActiveDeliveriesCount()).isZero();
    }

    @Test
    void concurrentAssignmentsNeverExceedPartnerMaxCapacity() throws Exception {
        // Make partner 2 & 3 OFFLINE, and set partner 1 to 2/3 workload (only 1 slot remaining)
        DeliveryPartner p1 = partnerRepository.findById(1L).orElseThrow();
        p1.setActiveDeliveriesCount(2);
        p1.setMaxActiveDeliveries(3);
        partnerRepository.save(p1);

        DeliveryPartner p2 = partnerRepository.findById(2L).orElseThrow();
        p2.setAvailabilityStatus(AvailabilityStatus.OFFLINE);
        partnerRepository.save(p2);

        DeliveryPartner p3 = partnerRepository.findById(3L).orElseThrow();
        p3.setAvailabilityStatus(AvailabilityStatus.OFFLINE);
        partnerRepository.save(p3);

        List<Long> orderIds = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            cartService.addItem(2L, new AddToCartRequest(1L, 1));
            OrderResponse order = orderService.checkout(2L, new CheckoutRequest(
                    null, null, null, null, PaymentMethod.UPI, SimulatedOutcome.FORCE_SUCCESS, null));
            orderIds.add(order.id());
        }

        ExecutorService pool = Executors.newFixedThreadPool(5);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger assigned = new AtomicInteger(0);
        AtomicInteger noCapacity = new AtomicInteger(0);
        List<Throwable> unexpected = new CopyOnWriteArrayList<>();

        for (Long orderId : orderIds) {
            pool.submit(() -> {
                try {
                    start.await(5, TimeUnit.SECONDS);
                    assignmentService.assignBestPartner(orderId);
                    assigned.incrementAndGet();
                } catch (BusinessRuleException ex) {
                    noCapacity.incrementAndGet();
                } catch (Throwable t) {
                    unexpected.add(t);
                }
            });
        }

        start.countDown();
        pool.shutdown();
        assertThat(pool.awaitTermination(20, TimeUnit.SECONDS)).isTrue();

        assertThat(unexpected).isEmpty();
        assertThat(assigned.get()).isEqualTo(1);
        assertThat(noCapacity.get()).isEqualTo(4);

        DeliveryPartner updatedP1 = partnerRepository.findById(1L).orElseThrow();
        assertThat(updatedP1.getActiveDeliveriesCount()).isEqualTo(3);
        assertThat(updatedP1.getAvailabilityStatus()).isEqualTo(AvailabilityStatus.BUSY);

        // Partner cannot toggle AVAILABLE while at max capacity
        String rider1Token = login("rider1@dispatchx.io", "DispatchX@123");
        mockMvc.perform(patch("/api/v1/delivery/me/availability")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + rider1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new UpdateAvailabilityRequest(AvailabilityStatus.AVAILABLE))))
                .andExpect(status().isUnprocessableEntity());
    }

    private String login(String email, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginRequest(email, password))))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString());
        return root.path("data").path("accessToken").asText();
    }
}
