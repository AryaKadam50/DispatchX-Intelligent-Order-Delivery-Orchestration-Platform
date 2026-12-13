package com.dispatchx.idempotency;

import com.dispatchx.auth.dto.LoginRequest;
import com.dispatchx.cart.dto.AddToCartRequest;
import com.dispatchx.inventory.repository.InventoryRepository;
import com.dispatchx.order.dto.CheckoutRequest;
import com.dispatchx.order.repository.OrderRepository;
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

import java.util.List;
import java.util.Set;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class IdempotencyIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private InventoryRepository inventoryRepository;

    @Test
    void replaysOriginalOrderOnDuplicateKeyAndRejectsModifiedPayload() throws Exception {
        String token = login("customer@dispatchx.io", "DispatchX@123");
        int initialStock = inventoryRepository.findByProductId(1L).orElseThrow().getAvailableQuantity();

        mockMvc.perform(post("/api/v1/cart/items")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AddToCartRequest(1L, 2))))
                .andExpect(status().isOk());

        CheckoutRequest payload = new CheckoutRequest(
                "14 Pali Hill", "Bandra", null, null, PaymentMethod.UPI, SimulatedOutcome.FORCE_SUCCESS, null);
        String key = "checkout-key-001";

        // First call -> 201 Created
        MvcResult first = mockMvc.perform(post("/api/v1/orders/checkout")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.status").value("PAYMENT_CONFIRMED"))
                .andReturn();

        long orderId = objectMapper.readTree(first.getResponse().getContentAsString())
                .path("data").path("id").asLong();

        // Identical retry -> 200 OK with exact same orderId, no duplicate order or stock deduction
        mockMvc.perform(post("/api/v1/orders/checkout")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(orderId));

        assertThat(orderRepository.count()).isEqualTo(1);
        assertThat(inventoryRepository.findByProductId(1L).orElseThrow().getAvailableQuantity())
                .isEqualTo(initialStock - 2);

        // Reuse same key with modified payload -> 409 Conflict
        CheckoutRequest modified = new CheckoutRequest(
                "999 Different Road", "Bandra", null, null, PaymentMethod.CARD, SimulatedOutcome.FORCE_SUCCESS, null);
        mockMvc.perform(post("/api/v1/orders/checkout")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(modified)))
                .andExpect(status().isConflict());
    }

    @Test
    void concurrentDuplicateCheckoutRequestsWithSameIdempotencyKeyCreateSingleOrder() throws Exception {
        String token = login("customer@dispatchx.io", "DispatchX@123");
        mockMvc.perform(post("/api/v1/cart/items")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AddToCartRequest(2L, 1))))
                .andExpect(status().isOk());

        CheckoutRequest payload = new CheckoutRequest(
                "14 Pali Hill", "Bandra", null, null, PaymentMethod.CARD, SimulatedOutcome.FORCE_SUCCESS, null);
        String body = objectMapper.writeValueAsString(payload);
        String key = "concurrent-idem-key-99";

        int threads = 8;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        Set<Long> returnedOrderIds = ConcurrentHashMap.newKeySet();
        List<Throwable> errors = new CopyOnWriteArrayList<>();

        for (int i = 0; i < threads; i++) {
            pool.submit(() -> {
                try {
                    start.await(5, TimeUnit.SECONDS);
                    MvcResult res = mockMvc.perform(post("/api/v1/orders/checkout")
                                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                                    .header("Idempotency-Key", key)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(body))
                            .andReturn();
                    int code = res.getResponse().getStatus();
                    assertThat(code).isIn(200, 201);
                    long id = objectMapper.readTree(res.getResponse().getContentAsString())
                            .path("data").path("id").asLong();
                    returnedOrderIds.add(id);
                } catch (Throwable t) {
                    errors.add(t);
                }
            });
        }

        start.countDown();
        pool.shutdown();
        assertThat(pool.awaitTermination(20, TimeUnit.SECONDS)).isTrue();

        assertThat(errors).isEmpty();
        assertThat(returnedOrderIds).hasSize(1);
        assertThat(orderRepository.count()).isEqualTo(1);
    }

    @Test
    void failedPreOrderCheckoutReplaysSameFailureDeterministically() throws Exception {
        String token = login("rohan@dispatchx.io", "DispatchX@123");
        CheckoutRequest payload = new CheckoutRequest(
                "220 Senapati Bapat Marg", "Lower Parel", null, null, PaymentMethod.UPI, SimulatedOutcome.AUTO, null);
        String key = "empty-cart-fail-key";

        mockMvc.perform(post("/api/v1/orders/checkout")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isUnprocessableEntity());

        mockMvc.perform(post("/api/v1/orders/checkout")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload)))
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
