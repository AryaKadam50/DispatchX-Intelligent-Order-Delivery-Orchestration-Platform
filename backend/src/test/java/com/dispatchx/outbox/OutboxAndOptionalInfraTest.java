package com.dispatchx.outbox;

import com.dispatchx.auth.dto.LoginRequest;
import com.dispatchx.cache.CatalogCacheService;
import com.dispatchx.cart.dto.AddToCartRequest;
import com.dispatchx.cart.service.CartService;
import com.dispatchx.common.config.RateLimitFilter;
import com.dispatchx.order.dto.CheckoutRequest;
import com.dispatchx.order.dto.OrderResponse;
import com.dispatchx.order.service.OrderService;
import com.dispatchx.outbox.entity.OutboxEvent;
import com.dispatchx.outbox.entity.OutboxStatus;
import com.dispatchx.outbox.repository.OutboxEventRepository;
import com.dispatchx.outbox.repository.ProcessedEventRepository;
import com.dispatchx.outbox.service.DomainEventConsumer;
import com.dispatchx.outbox.service.EventPublisher;
import com.dispatchx.outbox.service.KafkaEventPublisher;
import com.dispatchx.outbox.service.KafkaOrderEventListener;
import com.dispatchx.outbox.service.OutboxService;
import com.dispatchx.payment.entity.PaymentMethod;
import com.dispatchx.payment.service.SimulatedPaymentGateway.SimulatedOutcome;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class OutboxAndOptionalInfraTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private CartService cartService;

    @Autowired
    private OrderService orderService;

    @Autowired
    private OutboxEventRepository outboxEventRepository;

    @Autowired
    private ProcessedEventRepository processedEventRepository;

    @Autowired
    private DomainEventConsumer domainEventConsumer;

    @Autowired
    private CatalogCacheService catalogCacheService;

    @Test
    void persistsOutboxEventsAtomicallyAndPublishesInLightweightDevMode() throws Exception {
        assertThat(catalogCacheService.isRedisBacked()).isFalse();

        cartService.addItem(2L, new AddToCartRequest(1L, 1));
        OrderResponse order = orderService.checkout(2L, new CheckoutRequest(
                null, null, null, null, PaymentMethod.UPI, SimulatedOutcome.FORCE_SUCCESS, null));

        List<OutboxEvent> orderEvents = outboxEventRepository
                .findByAggregateTypeAndAggregateIdOrderByIdAsc("Order", String.valueOf(order.id()));
        assertThat(orderEvents)
                .extracting(OutboxEvent::getEventType)
                .containsExactly("OrderCreated", "InventoryReserved", "PaymentCompleted");
        assertThat(orderEvents).allMatch(e -> e.getStatus() == OutboxStatus.PENDING);

        String adminToken = login("admin@dispatchx.io", "DispatchX@123");

        // Relay events via Admin Outbox API (Kafka disabled -> in-process idempotent consumer)
        mockMvc.perform(post("/api/v1/admin/outbox/relay")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.publishedCount").value(3));

        List<OutboxEvent> published = outboxEventRepository
                .findByAggregateTypeAndAggregateIdOrderByIdAsc("Order", String.valueOf(order.id()));
        assertThat(published).allMatch(e -> e.getStatus() == OutboxStatus.PUBLISHED && e.getPublishedAt() != null);

        // Verify idempotent consumer recorded all 3 events
        for (OutboxEvent evt : published) {
            assertThat(processedEventRepository.existsByEventIdAndConsumerGroup(
                    evt.getEventId(), DomainEventConsumer.DEFAULT_CONSUMER_GROUP)).isTrue();
            // Duplicate delivery must be ignored safely
            boolean consumedAgain = domainEventConsumer.consumeIdempotently(
                    evt.getEventId(), evt.getEventType(), evt.getAggregateId(),
                    evt.getPayload(), DomainEventConsumer.DEFAULT_CONSUMER_GROUP);
            assertThat(consumedAgain).isFalse();
        }

        // Admin summary reflects outbox & disabled infra flags
        mockMvc.perform(get("/api/v1/admin/summary")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.outboxPublishedCount").value(3))
                .andExpect(jsonPath("$.data.kafkaEnabled").value(false))
                .andExpect(jsonPath("$.data.redisCacheEnabled").value(false));
    }

    @Test
    void outboxRetriesAndMovesToDeadLetterAfterMaxRetries() {
        OutboxEventRepository mockRepo = mock(OutboxEventRepository.class);
        EventPublisher failingPublisher = evt -> {
            throw new RuntimeException("Simulated Kafka broker timeout");
        };
        OutboxService testOutboxService = new OutboxService(mockRepo, failingPublisher, objectMapper, 10, 2);

        OutboxEvent event = new OutboxEvent("evt-fail-1", "Order", "99", "OrderCreated", "{}", 2);
        when(mockRepo.findDueEvents(org.mockito.ArgumentMatchers.any(Instant.class), org.mockito.ArgumentMatchers.any()))
                .thenReturn(List.of(event));

        // Attempt 1 -> FAILED with retryCount 1
        assertThat(testOutboxService.relayPendingEvents()).isZero();
        assertThat(event.getStatus()).isEqualTo(OutboxStatus.FAILED);
        assertThat(event.getRetryCount()).isEqualTo(1);
        assertThat(event.getLastError()).contains("Simulated Kafka broker timeout");

        // Attempt 2 -> DEAD_LETTER with retryCount 2
        event.setNextAttemptAt(Instant.now().minusSeconds(1));
        assertThat(testOutboxService.relayPendingEvents()).isZero();
        assertThat(event.getStatus()).isEqualTo(OutboxStatus.DEAD_LETTER);
        assertThat(event.getRetryCount()).isEqualTo(2);
    }

    @Test
    @SuppressWarnings("unchecked")
    void kafkaPublisherAndListenerRouteIdempotentlyWhenEnabled() throws Exception {
        KafkaTemplate<String, String> mockTemplate = mock(KafkaTemplate.class);
        when(mockTemplate.send(anyString(), anyString(), anyString()))
                .thenAnswer(inv -> CompletableFuture.completedFuture(null));

        KafkaEventPublisher publisher = new KafkaEventPublisher(mockTemplate, objectMapper, "dispatchx.order-events");
        OutboxEvent evt = new OutboxEvent("kafka-evt-1", "Order", "10", "OrderCreated", "{\"orderId\":10}", 5);
        publisher.publish(evt);

        String envelope = objectMapper.writeValueAsString(java.util.Map.of(
                "eventId", "kafka-evt-1",
                "eventType", "OrderCreated",
                "aggregateType", "Order",
                "aggregateId", "10",
                "payload", "{\"orderId\":10}"
        ));
        KafkaOrderEventListener listener = new KafkaOrderEventListener(domainEventConsumer, objectMapper);
        listener.onMessage(envelope);
        listener.onMessage(envelope); // duplicate delivery

        assertThat(processedEventRepository.existsByEventIdAndConsumerGroup("kafka-evt-1", "kafka-order-consumer"))
                .isTrue();
    }

    @Test
    @SuppressWarnings("unchecked")
    void rateLimitFilterEnforcesThresholdWithoutRedis() throws Exception {
        ObjectProvider<org.springframework.data.redis.core.StringRedisTemplate> emptyProvider =
                mock(ObjectProvider.class);
        RateLimitFilter filter = new RateLimitFilter(true, false, 2, emptyProvider, objectMapper);

        for (int i = 0; i < 2; i++) {
            MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/v1/stores");
            req.setRemoteAddr("10.0.0.1");
            MockHttpServletResponse res = new MockHttpServletResponse();
            filter.doFilter(req, res, new MockFilterChain());
            assertThat(res.getStatus()).isEqualTo(200);
        }

        MockHttpServletRequest blockedReq = new MockHttpServletRequest("GET", "/api/v1/stores");
        blockedReq.setRemoteAddr("10.0.0.1");
        MockHttpServletResponse blockedRes = new MockHttpServletResponse();
        filter.doFilter(blockedReq, blockedRes, new MockFilterChain());
        assertThat(blockedRes.getStatus()).isEqualTo(429);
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
