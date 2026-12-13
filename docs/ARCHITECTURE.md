# DispatchX System Architecture

## 1. Architectural Style: Modular Monolith First
DispatchX intentionally uses a **single deployable Spring Boot 3.4.5 modular monolith** backed by PostgreSQL 17, paired with a standalone lightweight **Python FastAPI ML inference service** and a **React + Vite SPA**.

- **Why a modular monolith?** Quick-commerce order placement touches inventory reservation, simulated payment, outbox persistence, and idempotency inside one ACID transaction boundary. Keeping these modules (`store`, `product`, `inventory`, `cart`, `order`, `payment`, `idempotency`, `delivery`, `eta`, `ai`, `outbox`, `analytics`, `cache`) in one JVM avoids distributed two-phase commits, network serialization overhead, and multi-JVM RAM bloat on an 8 GB RAM host.
- **Why a separate Python ML service?** Separating Scikit-learn model serving (`ml-service/`) behind HTTP/JSON (`POST /predict-eta`) preserves clean language boundaries (Python ML ecosystem vs Java Spring backend) while allowing the Java backend to operate uninterrupted via rule-based fallback (`EtaPredictionService.computeRuleBasedFallback`) whenever `ml-service` is down.

See visual diagrams in:
- [High-Level Architecture](architecture/high-level-architecture.md)
- [Order Lifecycle Sequence](architecture/order-lifecycle-sequence.md)
- [Idempotency & Concurrency](architecture/idempotency-and-concurrency.md)
- [ETA Prediction Flow](architecture/eta-prediction-flow.md)
- [AI Operations Assistant](architecture/ai-operations-assistant.md)

---

## 2. Backend Package Breakdown (`com.dispatchx.*`)

| Package | Responsibility | Key Components |
|---|---|---|
| `auth`, `user`, `customer` | Registration, login, BCrypt hashing, HS256 JWT issuance, RBAC (`CUSTOMER`, `ADMIN`, `DELIVERY_PARTNER`) | `AuthController`, `AuthService`, `JwtService`, `JwtAuthenticationFilter` |
| `store`, `product`, `inventory` | Active store filtering, paginated catalog queries, stock reservation/release (`SELECT FOR UPDATE` + `@Version`) | `StoreService`, `ProductService`, `InventoryService`, `InventoryRepository` |
| `cache` | Optional Redis catalog caching + invalidation; transparent in-memory no-op fallback when `REDIS_ENABLED=false` | `CatalogCacheService` |
| `cart`, `order`, `payment` | Server-priced shopping cart, single-store enforcement, order lifecycle state machine, simulated payment success/failure | `CartService`, `OrderService`, `OrderPersistenceService`, `SimulatedPaymentGateway`, `OrderStatus` |
| `idempotency` | Request-bound checkout deduplication via `Idempotency-Key` + SHA-256 request fingerprint | `IdempotencyService`, `IdempotencyStoreService`, `IdempotencyRecord` |
| `delivery` | Haversine geographic distance, weighted partner scoring (`0.50 distance + 0.30 workload + 0.20 historical ETA`), partner capacity lock | `DeliveryAssignmentService`, `HaversineCalculator` |
| `eta` | Assignment-time ML inference client (`1.5s/2.5s` timeouts), response validation, rule-based fallback, actual duration & MAE tracking | `EtaPredictionClient`, `EtaPredictionService`, `AdminEtaController` |
| `ai` | Read-only Admin Operations Copilot with Spring AI 1.0.0 `@Tool` calling, SSE streaming, ownership & prompt hardening, offline `DEMO_DETERMINISTIC` mode | `AiAssistantService`, `OperationsAssistantTools`, `PromptGuardService`, `AdminAiAssistantController` |
| `outbox` | Transactional Outbox persistence, scheduled relay, exponential backoff retries, dead-letter tracking, idempotent event consumers, optional Kafka + `.DLT` | `OutboxService`, `OutboxRelayScheduler`, `DomainEventConsumer`, `KafkaEventPublisher` |
| `common` | Security filter chain, per-IP rate limiting, global exception handler, correlation-ID JSON logging, low-cardinality Micrometer metrics | `SecurityConfig`, `RateLimitFilter`, `GlobalExceptionHandler`, `RequestCorrelationFilter`, `DispatchXMetrics` |

---

## 3. Core Engineering Mechanisms

### Order Lifecycle State Machine (`OrderStatus`)
```
CREATED -> INVENTORY_RESERVED -> PAYMENT_CONFIRMED -> PREPARING -> READY_FOR_PICKUP -> OUT_FOR_DELIVERY -> DELIVERED
                                         |               |                |
                                         +---------------+----------------+--> CANCELLED / DELIVERY_FAILED
                         INVENTORY_RESERVED -> PAYMENT_FAILED
```
Invalid transitions raise `409 Conflict` / `422 Unprocessable Entity` via `BusinessRuleException`. Cancelling or failing restores reserved inventory and resets active partner workload if assigned.

### Weighted Delivery Partner Assignment
In `DeliveryAssignmentService`:
- Excludes partners who are not `AVAILABLE` or have `activeDeliveriesCount >= maxActiveDeliveries`.
- Locks candidate rows cleanly during assignment to prevent concurrent capacity over-allocation.
- Computes distance via Haversine (`partner -> store` + `store -> delivery`), then minimizes:
  $$\text{Score} = 0.50 \cdot \text{normDistance} + 0.30 \cdot \text{normWorkload} + 0.20 \cdot \text{normHistoricalAvgEta}$$
- Persists `assignmentScore`, `distanceKm`, and human-readable `assignmentReason` for auditability and AI tool inspection.

### Transactional Outbox & Optional Kafka
Every order/payment/delivery state transition writes an `OutboxEvent` in the **same PostgreSQL transaction**. `OutboxRelayScheduler` polls `PENDING` / retryable `FAILED` rows every `3000ms` (configurable), tracks `retry_count` / `next_attempt_at` / `DEAD_LETTER`, and publishes either to `InProcessEventPublisher` (`dev` default) or `KafkaEventPublisher` (`KAFKA_ENABLED=true`). Consumers record `(event_id, consumer_group)` in `processed_events` for idempotent handling.
