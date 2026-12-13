package com.dispatchx.observability;

import com.dispatchx.auth.dto.LoginRequest;
import com.dispatchx.cart.dto.AddToCartRequest;
import com.dispatchx.cart.service.CartService;
import com.dispatchx.delivery.dto.UpdateDeliveryStatusRequest;
import com.dispatchx.delivery.entity.DeliveryStatus;
import com.dispatchx.order.dto.CheckoutRequest;
import com.dispatchx.order.dto.OrderResponse;
import com.dispatchx.order.service.OrderService;
import com.dispatchx.payment.entity.PaymentMethod;
import com.dispatchx.payment.service.SimulatedPaymentGateway.SimulatedOutcome;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.actuate.observability.AutoConfigureObservability;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@AutoConfigureObservability
@ActiveProfiles("test")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class ObservabilityIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private CartService cartService;

    @Autowired
    private OrderService orderService;

    @Test
    void enforcesActuatorAccessControlAndExposesLowCardinalityPrometheusMetrics() throws Exception {
        String adminToken = login("admin@dispatchx.io", "DispatchX@123");
        String customerToken = login("customer@dispatchx.io", "DispatchX@123");
        String riderToken = login("rider1@dispatchx.io", "DispatchX@123");

        // Unauthenticated cannot access /actuator/prometheus or /actuator/metrics
        mockMvc.perform(get("/actuator/prometheus")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/actuator/metrics")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/actuator/health")).andExpect(status().isOk());

        // Customer cannot access /actuator/prometheus or /actuator/metrics
        mockMvc.perform(get("/actuator/prometheus")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/actuator/metrics")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken))
                .andExpect(status().isForbidden());

        // Scrape token is rejected outside /actuator/prometheus (401 Unauthorized)
        mockMvc.perform(get("/actuator/metrics")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer test-scrape-token-999"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/admin/summary")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer test-scrape-token-999"))
                .andExpect(status().isUnauthorized());

        // Execute business flow: failure + success + idempotent replay + delivery + completion
        cartService.addItem(2L, new AddToCartRequest(1L, 1));
        orderService.checkout(2L, new CheckoutRequest(
                null, null, null, null, PaymentMethod.UPI, SimulatedOutcome.FORCE_FAILURE, null), "obs-fail-1");

        OrderResponse okOrder = orderService.checkout(2L, new CheckoutRequest(
                null, null, null, null, PaymentMethod.CARD, SimulatedOutcome.FORCE_SUCCESS, null), "obs-ok-1").result();
        orderService.checkout(2L, new CheckoutRequest(
                null, null, null, null, PaymentMethod.CARD, SimulatedOutcome.FORCE_SUCCESS, null), "obs-ok-1");

        MvcResult assignRes = mockMvc.perform(post("/api/v1/admin/orders/" + okOrder.id() + "/assign-delivery")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .header("X-Correlation-ID", "corr-obs-123"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Correlation-ID", "corr-obs-123"))
                .andReturn();

        long deliveryId = objectMapper.readTree(assignRes.getResponse().getContentAsString())
                .path("data").path("deliveryId").asLong();

        mockMvc.perform(patch("/api/v1/delivery/assignments/" + deliveryId + "/status")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + riderToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateDeliveryStatusRequest(DeliveryStatus.ACCEPTED))))
                .andExpect(status().isOk());
        mockMvc.perform(patch("/api/v1/delivery/assignments/" + deliveryId + "/status")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + riderToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateDeliveryStatusRequest(DeliveryStatus.OUT_FOR_DELIVERY))))
                .andExpect(status().isOk());
        mockMvc.perform(patch("/api/v1/delivery/assignments/" + deliveryId + "/status")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + riderToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateDeliveryStatusRequest(DeliveryStatus.DELIVERED))))
                .andExpect(status().isOk());

        // Invalid / malformed JWT rejected cleanly (401 Unauthorized)
        mockMvc.perform(get("/api/v1/orders")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer invalid.jwt.token.payload"))
                .andExpect(status().isUnauthorized());

        // Unknown route for authenticated caller returns 404 rather than 500
        mockMvc.perform(get("/api/v1/nonexistent-endpoint")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken))
                .andExpect(status().isNotFound());

        // Scrape Prometheus with configured bearer scrape token
        MvcResult promRes = mockMvc.perform(get("/actuator/prometheus")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer test-scrape-token-999"))
                .andExpect(status().isOk())
                .andReturn();
        String body = promRes.getResponse().getContentAsString();

        assertThat(body).contains("http_server_requests_seconds");
        assertThat(body).contains("jvm_memory_used_bytes");
        assertThat(body).contains("hikaricp_connections_active");
        assertThat(body).contains("dispatchx_orders_placed_total");
        assertThat(body).contains("dispatchx_payments_total");
        assertThat(body).contains("dispatchx_delivery_assignments_total");
        assertThat(body).contains("dispatchx_delivery_completed_total");
        assertThat(body).contains("dispatchx_eta_predictions_total");
        assertThat(body).contains("dispatchx_eta_prediction_error_minutes");
        assertThat(body).contains("dispatchx_checkout_duration_seconds");
        assertThat(body).contains("dispatchx_outbox_pending");
        assertThat(body).contains("dispatchx_idempotency_events_total");
        assertThat(body).doesNotContain("dispatchx_eta_prediction_error_minutes_bucket");

        // Never expose PII or high-cardinality order/customer identifiers in metric labels
        assertThat(body).doesNotContain("customer@dispatchx.io");
        assertThat(body).doesNotContain(okOrder.orderNumber());
        assertThat(body).doesNotContain("invalid.jwt.token");

        // Outbox backlog gauge updates after relay
        mockMvc.perform(post("/api/v1/admin/outbox/relay")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk());
        mockMvc.perform(get("/actuator/metrics/dispatchx.outbox.pending")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk());
    }

    @Test
    void sanitizesOrGeneratesCorrelationIdHeader() throws Exception {
        MvcResult generated = mockMvc.perform(get("/api/v1/stores")
                        .header("X-Correlation-ID", "bad\nheader\rvalue"))
                .andExpect(status().isOk())
                .andReturn();
        String corr = generated.getResponse().getHeader("X-Correlation-ID");
        assertThat(corr).isNotBlank().matches("^[0-9a-f-]{36}$");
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
