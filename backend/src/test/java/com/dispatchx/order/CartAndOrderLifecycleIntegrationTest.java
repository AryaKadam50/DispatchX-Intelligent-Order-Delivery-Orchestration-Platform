package com.dispatchx.order;

import com.dispatchx.auth.dto.LoginRequest;
import com.dispatchx.cart.dto.AddToCartRequest;
import com.dispatchx.cart.dto.UpdateCartItemRequest;
import com.dispatchx.inventory.dto.InventoryUpdateRequest;
import com.dispatchx.inventory.entity.Inventory;
import com.dispatchx.inventory.repository.InventoryRepository;
import com.dispatchx.order.dto.CheckoutRequest;
import com.dispatchx.order.dto.UpdateOrderStatusRequest;
import com.dispatchx.order.entity.OrderStatus;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class CartAndOrderLifecycleIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private InventoryRepository inventoryRepository;

    @Test
    void fullCustomerJourneyAndAdminOrderLifecycle() throws Exception {
        String customerToken = login("customer@dispatchx.io", "DispatchX@123");
        String adminToken = login("admin@dispatchx.io", "DispatchX@123");

        int initialMilkStock = inventoryRepository.findByProductId(1L).orElseThrow().getAvailableQuantity();

        // Add 2x Milk (85.00 each = 170.00 + 25.00 delivery = 195.00)
        mockMvc.perform(post("/api/v1/cart/items")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AddToCartRequest(1L, 2))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.subtotalAmount").value(170.00))
                .andExpect(jsonPath("$.data.deliveryFee").value(25.00))
                .andExpect(jsonPath("$.data.totalAmount").value(195.00))
                .andExpect(jsonPath("$.data.checkoutReady").value(true));

        // Cross-store item rejected (Product 5 is in Store 2)
        mockMvc.perform(post("/api/v1/cart/items")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AddToCartRequest(5L, 1))))
                .andExpect(status().isUnprocessableEntity());

        // Checkout with FORCE_SUCCESS
        CheckoutRequest checkout = new CheckoutRequest(
                null, null, null, null, PaymentMethod.UPI, SimulatedOutcome.FORCE_SUCCESS, null);
        MvcResult checkoutRes = mockMvc.perform(post("/api/v1/orders/checkout")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(checkout)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.status").value("PAYMENT_CONFIRMED"))
                .andExpect(jsonPath("$.data.payment.status").value("SUCCEEDED"))
                .andExpect(jsonPath("$.data.totalAmount").value(195.00))
                .andReturn();

        long orderId = objectMapper.readTree(checkoutRes.getResponse().getContentAsString())
                .path("data").path("id").asLong();

        // Inventory updated cleanly and cart cleared
        Inventory afterCheckout = inventoryRepository.findByProductId(1L).orElseThrow();
        assertThat(afterCheckout.getAvailableQuantity()).isEqualTo(initialMilkStock - 2);
        assertThat(afterCheckout.getReservedQuantity()).isZero();

        mockMvc.perform(get("/api/v1/cart")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(0));

        // Invalid transition rejected (PAYMENT_CONFIRMED -> DELIVERED)
        mockMvc.perform(patch("/api/v1/admin/orders/" + orderId + "/status")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new UpdateOrderStatusRequest(OrderStatus.DELIVERED, null))))
                .andExpect(status().isUnprocessableEntity());

        // Valid admin state transitions through DELIVERED
        for (OrderStatus next : new OrderStatus[]{
                OrderStatus.PREPARING,
                OrderStatus.READY_FOR_PICKUP,
                OrderStatus.OUT_FOR_DELIVERY,
                OrderStatus.DELIVERED
        }) {
            mockMvc.perform(patch("/api/v1/admin/orders/" + orderId + "/status")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new UpdateOrderStatusRequest(next, null))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.status").value(next.name()));
        }

        // Cannot cancel already delivered order
        mockMvc.perform(post("/api/v1/orders/" + orderId + "/cancel")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    void failedPaymentRestoresInventoryAndPersistsFailedOrder() throws Exception {
        String customerToken = login("customer@dispatchx.io", "DispatchX@123");
        int initialLoafStock = inventoryRepository.findByProductId(2L).orElseThrow().getAvailableQuantity();

        mockMvc.perform(post("/api/v1/cart/items")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AddToCartRequest(2L, 3))))
                .andExpect(status().isOk());

        CheckoutRequest failCheckout = new CheckoutRequest(
                "14 Pali Hill", "Bandra", null, null, PaymentMethod.CARD, SimulatedOutcome.FORCE_FAILURE, null);
        mockMvc.perform(post("/api/v1/orders/checkout")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(failCheckout)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.status").value("PAYMENT_FAILED"))
                .andExpect(jsonPath("$.data.payment.status").value("FAILED"));

        Inventory restored = inventoryRepository.findByProductId(2L).orElseThrow();
        assertThat(restored.getAvailableQuantity()).isEqualTo(initialLoafStock);
        assertThat(restored.getReservedQuantity()).isZero();
    }

    @Test
    void rollsBackEntireReservationWhenSecondCartItemHasInsufficientStock() throws Exception {
        String customerToken = login("customer@dispatchx.io", "DispatchX@123");
        String adminToken = login("admin@dispatchx.io", "DispatchX@123");

        int initialMilkStock = inventoryRepository.findByProductId(1L).orElseThrow().getAvailableQuantity();

        // Add 2x Milk (product 1) and 4x Avocado (product 3)
        mockMvc.perform(post("/api/v1/cart/items")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AddToCartRequest(1L, 2))))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/cart/items")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AddToCartRequest(3L, 4))))
                .andExpect(status().isOk());

        // Simulate concurrent stock depletion on product 3 so only 1 remains before checkout
        mockMvc.perform(put("/api/v1/admin/inventory/3")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new InventoryUpdateRequest(1, 5))))
                .andExpect(status().isOk());

        // Checkout must fail with 422 and rollback product 1 reservation too
        CheckoutRequest checkout = new CheckoutRequest(
                null, null, null, null, PaymentMethod.CARD, SimulatedOutcome.FORCE_SUCCESS, null);
        mockMvc.perform(post("/api/v1/orders/checkout")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(checkout)))
                .andExpect(status().isUnprocessableEntity());

        Inventory milkAfterRollback = inventoryRepository.findByProductId(1L).orElseThrow();
        assertThat(milkAfterRollback.getAvailableQuantity()).isEqualTo(initialMilkStock);
        assertThat(milkAfterRollback.getReservedQuantity()).isZero();
    }

    @Test
    void enforcesCustomerDataIsolationAndInsufficientStockOnCart() throws Exception {
        String customer1Token = login("customer@dispatchx.io", "DispatchX@123");
        String customer2Token = login("rohan@dispatchx.io", "DispatchX@123");

        // Adding more than available stock rejected
        mockMvc.perform(post("/api/v1/cart/items")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customer1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AddToCartRequest(3L, 49))))
                .andExpect(status().isUnprocessableEntity());

        // Customer 1 places an order (free delivery check: 4x 130 = 520 >= 499 => deliveryFee 0)
        mockMvc.perform(post("/api/v1/cart/items")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customer1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AddToCartRequest(4L, 4))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.deliveryFee").value(0.00));

        // Update quantity via PUT
        mockMvc.perform(put("/api/v1/cart/items/4")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customer1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateCartItemRequest(4))))
                .andExpect(status().isOk());

        MvcResult res = mockMvc.perform(post("/api/v1/orders/checkout")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customer1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CheckoutRequest(
                                null, null, null, null, PaymentMethod.WALLET, SimulatedOutcome.AUTO, null))))
                .andExpect(status().isCreated())
                .andReturn();
        long orderId = objectMapper.readTree(res.getResponse().getContentAsString())
                .path("data").path("id").asLong();

        // Customer 2 must be blocked (403) from reading or cancelling Customer 1's order
        mockMvc.perform(get("/api/v1/orders/" + orderId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customer2Token))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/orders/" + orderId + "/status")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customer2Token))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/orders/" + orderId + "/cancel")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customer2Token))
                .andExpect(status().isForbidden());

        // Customer 1 cancels -> stock restored & payment refunded
        int stockBeforeCancel = inventoryRepository.findByProductId(4L).orElseThrow().getAvailableQuantity();
        mockMvc.perform(post("/api/v1/orders/" + orderId + "/cancel")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customer1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CANCELLED"))
                .andExpect(jsonPath("$.data.payment.status").value("REFUNDED"));

        assertThat(inventoryRepository.findByProductId(4L).orElseThrow().getAvailableQuantity())
                .isEqualTo(stockBeforeCancel + 4);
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
