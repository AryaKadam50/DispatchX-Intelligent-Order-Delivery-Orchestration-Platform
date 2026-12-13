package com.dispatchx.eta;

import com.dispatchx.auth.dto.LoginRequest;
import com.dispatchx.cart.dto.AddToCartRequest;
import com.dispatchx.cart.service.CartService;
import com.dispatchx.delivery.dto.UpdateDeliveryStatusRequest;
import com.dispatchx.delivery.entity.DeliveryStatus;
import com.dispatchx.eta.client.EtaPredictionClient;
import com.dispatchx.eta.dto.MlEtaRequest;
import com.dispatchx.eta.dto.MlEtaResponse;
import com.dispatchx.eta.entity.EtaPrediction;
import com.dispatchx.eta.entity.PredictionSource;
import com.dispatchx.eta.repository.EtaPredictionRepository;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.net.SocketTimeoutException;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class EtaPredictionIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private CartService cartService;

    @Autowired
    private OrderService orderService;

    @Autowired
    private EtaPredictionRepository etaRepository;

    @MockitoBean
    private EtaPredictionClient etaPredictionClient;

    @Test
    void usesMlPredictionOnAssignmentAndComputesActualVsPredictedOnDelivery() throws Exception {
        when(etaPredictionClient.predict(any(MlEtaRequest.class)))
                .thenAnswer(inv -> {
                    MlEtaRequest req = inv.getArgument(0);
                    return new MlEtaResponse(req.orderId(), 17.4, "eta-rf-v1.0.0", "RandomForestRegressor", "ML_SUCCESS");
                });

        String adminToken = login("admin@dispatchx.io", "DispatchX@123");
        String customerToken = login("customer@dispatchx.io", "DispatchX@123");
        String riderToken = login("rider1@dispatchx.io", "DispatchX@123");

        cartService.addItem(2L, new AddToCartRequest(1L, 1));
        OrderResponse order = orderService.checkout(2L, new CheckoutRequest(
                null, null, null, null, PaymentMethod.UPI, SimulatedOutcome.FORCE_SUCCESS, null));

        // Assign delivery -> triggers ML ETA prediction
        MvcResult assignRes = mockMvc.perform(post("/api/v1/admin/orders/" + order.id() + "/assign-delivery")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.etaPrediction.predictedDurationMinutes").value(17.4))
                .andExpect(jsonPath("$.data.etaPrediction.predictionSource").value("ML_SERVICE"))
                .andExpect(jsonPath("$.data.etaPrediction.modelVersion").value("eta-rf-v1.0.0"))
                .andReturn();

        long deliveryId = objectMapper.readTree(assignRes.getResponse().getContentAsString())
                .path("data").path("deliveryId").asLong();

        // Customer order status API returns ETA prediction
        mockMvc.perform(get("/api/v1/orders/" + order.id() + "/status")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.etaPrediction.predictedDurationMinutes").value(17.4))
                .andExpect(jsonPath("$.data.etaPrediction.predictionSource").value("ML_SERVICE"));

        // Progress delivery -> DELIVERED -> actual vs predicted error calculated & persisted
        for (DeliveryStatus nextStatus : new DeliveryStatus[]{
                DeliveryStatus.ACCEPTED, DeliveryStatus.OUT_FOR_DELIVERY
        }) {
            mockMvc.perform(patch("/api/v1/delivery/assignments/" + deliveryId + "/status")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + riderToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new UpdateDeliveryStatusRequest(nextStatus))))
                    .andExpect(status().isOk());
        }

        mockMvc.perform(patch("/api/v1/delivery/assignments/" + deliveryId + "/status")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + riderToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateDeliveryStatusRequest(DeliveryStatus.DELIVERED))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.etaPrediction.actualDurationMinutes").isNumber())
                .andExpect(jsonPath("$.data.etaPrediction.absoluteErrorMinutes").isNumber());

        // Admin ETA analytics exposes MAE and comparison points
        mockMvc.perform(get("/api/v1/admin/eta/analytics")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalPredictions").value(1))
                .andExpect(jsonPath("$.data.completedComparisons").value(1))
                .andExpect(jsonPath("$.data.mlPredictionsCount").value(1))
                .andExpect(jsonPath("$.data.meanAbsoluteErrorMinutes").isNumber())
                .andExpect(jsonPath("$.data.actualVsPredicted.length()").value(1));
    }

    @Test
    void fallsBackToRuleBasedEtaWhenFastApiTimesOutOrIsUnavailable() throws Exception {
        when(etaPredictionClient.predict(any(MlEtaRequest.class)))
                .thenThrow(new RuntimeException("Read timed out", new SocketTimeoutException("Read timed out")));

        String adminToken = login("admin@dispatchx.io", "DispatchX@123");
        cartService.addItem(2L, new AddToCartRequest(1L, 1));
        OrderResponse order = orderService.checkout(2L, new CheckoutRequest(
                null, null, null, null, PaymentMethod.CARD, SimulatedOutcome.FORCE_SUCCESS, null));

        mockMvc.perform(post("/api/v1/admin/orders/" + order.id() + "/assign-delivery")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.etaPrediction.predictionSource").value("RULE_BASED_FALLBACK"))
                .andExpect(jsonPath("$.data.etaPrediction.predictionStatus").value("FALLBACK_TIMEOUT"))
                .andExpect(jsonPath("$.data.etaPrediction.modelVersion").value("rule-fallback-v1"))
                .andExpect(jsonPath("$.data.etaPrediction.predictedDurationMinutes").isNumber());

        // Recalculate creates a second history row without modifying the first prediction
        mockMvc.perform(post("/api/v1/admin/eta/orders/" + order.id() + "/recalculate")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk());

        List<EtaPrediction> history = etaRepository.findByOrderIdOrderByCreatedAtDescIdDesc(order.id());
        assertThat(history).hasSize(2);
        assertThat(history).allMatch(p -> p.getPredictionSource() == PredictionSource.RULE_BASED_FALLBACK);
    }

    @Test
    void fallsBackWhenMlServiceReturnsInvalidPayload() throws Exception {
        when(etaPredictionClient.predict(any(MlEtaRequest.class)))
                .thenThrow(new EtaPredictionClient.InvalidMlResponseException("ML predicted duration invalid: NaN"));

        String adminToken = login("admin@dispatchx.io", "DispatchX@123");
        cartService.addItem(2L, new AddToCartRequest(1L, 1));
        OrderResponse order = orderService.checkout(2L, new CheckoutRequest(
                null, null, null, null, PaymentMethod.UPI, SimulatedOutcome.FORCE_SUCCESS, null));

        mockMvc.perform(post("/api/v1/admin/orders/" + order.id() + "/assign-delivery")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.etaPrediction.predictionSource").value("RULE_BASED_FALLBACK"))
                .andExpect(jsonPath("$.data.etaPrediction.predictionStatus").value("FALLBACK_INVALID_RESPONSE"))
                .andExpect(jsonPath("$.data.etaPrediction.predictedDurationMinutes").isNumber());
    }

    @Test
    void duplicateAssignDeliveryCallDoesNotDuplicateEtaPrediction() throws Exception {
        when(etaPredictionClient.predict(any(MlEtaRequest.class)))
                .thenAnswer(inv -> {
                    MlEtaRequest req = inv.getArgument(0);
                    return new MlEtaResponse(req.orderId(), 16.0, "eta-rf-v1.0.0", "RandomForestRegressor", "ML_SUCCESS");
                });

        String adminToken = login("admin@dispatchx.io", "DispatchX@123");
        cartService.addItem(2L, new AddToCartRequest(1L, 1));
        OrderResponse order = orderService.checkout(2L, new CheckoutRequest(
                null, null, null, null, PaymentMethod.CARD, SimulatedOutcome.FORCE_SUCCESS, null));

        mockMvc.perform(post("/api/v1/admin/orders/" + order.id() + "/assign-delivery")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/admin/orders/" + order.id() + "/assign-delivery")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk());

        List<EtaPrediction> history = etaRepository.findByOrderIdOrderByCreatedAtDescIdDesc(order.id());
        assertThat(history).hasSize(1);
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
