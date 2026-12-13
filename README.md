# DispatchX — Intelligent Order & Delivery Orchestration Platform

DispatchX is a production-inspired quick-commerce order and delivery orchestration platform built with **Java 21**, **Spring Boot 3**, **PostgreSQL**, **React + Vite**, **Apache Kafka** (Transactional Outbox), **Redis**, **Python/FastAPI + Scikit-learn**, and **Spring AI**.

Designed specifically to run smoothly on an **8 GB RAM MacBook Air** via a lightweight development profile (`dev`) that requires **zero external message brokers, caches, or local LLMs**, while supporting full distributed infrastructure (`Kafka`, `Redis`, `Prometheus`, `Grafana`, `Kubernetes`) via optional modules and Docker Compose profiles.

---

## Architecture Overview

DispatchX is structured as a **modular monolith** with strict module boundaries (`auth`, `user`, `customer`, `store`, `product`, `inventory`, `cart`, `order`, `payment`, `idempotency`, `delivery`, `outbox`, `cache`, `analytics`, `ai`), DTO isolation, Flyway schema versioning, and centralized error handling.

```
[ React + Vite Dashboard ]
           │  HTTPS / REST + JWT + Idempotency-Key + RateLimitFilter
           ▼
[ Spring Boot 3.4.5 Modular Monolith ]
   ├── Auth & RBAC (JWT + BCrypt)
   ├── Stores, Catalog & Atomic Inventory ◄──► [ Optional Redis Cache (Catalog & Rate Limit) ]
   ├── Shopping Cart & Idempotent Checkout
   ├── Simulated Payment Gateway & Stock Restoration
   ├── Weighted Delivery Assignment (Haversine + Pessimistic Capacity Lock)
   └── Transactional Outbox Relay
          ├── (KAFKA_ENABLED=false) ──► [ InProcessEventPublisher ] ──► [ Idempotent DomainEventConsumer ]
          └── (KAFKA_ENABLED=true)  ──► [ Apache Kafka + .DLT ]     ──► [ KafkaOrderEventListener ]
           │
           ▼
[ PostgreSQL 17 (Flyway V1–V4, Pessimistic & Optimistic Locks, Outbox, Idempotency) ]
```

---

## Implementation Phases

- [x] **Phase 1: Project Foundation** — Repository setup, Spring Boot 3.4.5 + Java 21, Flyway + PostgreSQL schema & seed data, JWT + BCrypt authentication, RBAC (`CUSTOMER`, `ADMIN`, `DELIVERY_PARTNER`), OpenAPI/Swagger, initial React + Vite UI.
- [x] **Phase 2: Core Order Management System** — Store & product management, atomic inventory locking, server-priced shopping cart, transactional checkout, simulated payment gateway, order lifecycle state machine, customer & admin APIs, React UI integration.
- [x] **Phase 3: Advanced Backend Engineering & Reliability** — 50-thread concurrency stress tests, SHA-256 `Idempotency-Key` checkout protection, weighted delivery partner assignment (Haversine + pessimistic capacity locks), Transactional Outbox + retries/DLQ + idempotent consumers, optional Kafka & Redis modules with Docker Compose profiles.
- [ ] **Phase 4: AI & Machine Learning** — Synthetic ETA dataset, Random Forest ETA model training/evaluation, FastAPI inference service + rule-based fallback, Spring AI Operations Assistant with read-only tool calling.
- [ ] **Phase 5: Frontend Dashboards** — ETA visualization charts, AI Operations Assistant chat UI, full telemetry visualizations.
- [ ] **Phase 6: Testing & Observability** — Extended integration/concurrency/AI tests, Micrometer + Prometheus + Grafana, k6 load tests.
- [ ] **Phase 7: Deployment & CI/CD** — Dockerfiles, Kubernetes manifests, GitHub Actions, Jenkinsfile, final documentation.

---

## Phase 3 Engineering Highlights

### 1. Concurrency & Overselling Prevention
- Multi-item stock reservations in [`InventoryService`](backend/src/main/java/com/dispatchx/inventory/service/InventoryService.java) sort items by `productId` ascending before acquiring `PESSIMISTIC_WRITE` (`SELECT ... FOR UPDATE`) locks, eliminating circular lock deadlocks across overlapping carts.
- `Inventory` retains `@Version` optimistic locking alongside database `CHECK (available_quantity >= 0)` and `CHECK (reserved_quantity >= 0)` constraints.
- Simultaneous checkouts from the same customer are serialized via a per-customer `ReentrantLock` in [`OrderService`](backend/src/main/java/com/dispatchx/order/service/OrderService.java), preventing duplicate orders even without an `Idempotency-Key`.

### 2. Checkout Idempotency (`Idempotency-Key`)
- `POST /api/v1/orders/checkout` accepts an optional `Idempotency-Key` header tracked in `idempotency_records` with a unique constraint on `(customer_id, endpoint, idempotency_key)`.
- Computes a SHA-256 fingerprint of the request payload:
  - Identical retry of a completed checkout replays the cached original `OrderResponse` (`200 OK`) without re-reserving or double-charging.
  - Concurrent duplicate requests with the same key wait for in-flight completion and return the same `orderId`.
  - Reusing a key with a modified payload returns `409 Conflict`.
  - Pre-order validation failures (`422`) are recorded as `FAILED` and replayed deterministically; clients retry with a fresh key after fixing cart/stock.

### 3. Intelligent Delivery Partner Assignment
- [`DeliveryAssignmentService`](backend/src/main/java/com/dispatchx/delivery/service/DeliveryAssignmentService.java) scores eligible `AVAILABLE` partners below `max_active_deliveries` using [`HaversineCalculator`](backend/src/main/java/com/dispatchx/delivery/service/HaversineCalculator.java):
  $$\text{Score} = 0.50 \times \text{normDistance} + 0.30 \times \text{normWorkload} + 0.20 \times \text{normETA}$$
- Lowest-scoring candidate wins deterministically; [`DeliveryPartnerRepository`](backend/src/main/java/com/dispatchx/delivery/repository/DeliveryPartnerRepository.java) acquires `PESSIMISTIC_WRITE` on the partner row before incrementing `active_deliveries_count` (marking `BUSY` at capacity), preventing concurrent assignments from exceeding capacity.
- Every assignment stores `distance_km`, `assignment_score`, `estimated_delivery_minutes`, and a human-readable `assignment_reason`.

### 4. Transactional Outbox & Optional Kafka / Redis
- Business transactions atomically persist events (`OrderCreated`, `InventoryReserved`, `PaymentCompleted`, `PaymentFailed`, `OrderPreparing`, `OrderReady`, `DeliveryAssigned`, `DeliveryStarted`, `OrderDelivered`, `OrderCancelled`) in `outbox_events`.
- [`OutboxRelayScheduler`](backend/src/main/java/com/dispatchx/outbox/service/OutboxRelayScheduler.java) relays due events with exponential backoff (`2^retry * 5s`) and moves exhausted events to `DEAD_LETTER`.
- **Lightweight Dev Mode (`KAFKA_ENABLED=false`, `REDIS_ENABLED=false`):** Routes events to [`InProcessEventPublisher`](backend/src/main/java/com/dispatchx/outbox/service/InProcessEventPublisher.java) → idempotent [`DomainEventConsumer`](backend/src/main/java/com/dispatchx/outbox/service/DomainEventConsumer.java) (deduplicated via `processed_events`), and uses [`NoOpCatalogCacheService`](backend/src/main/java/com/dispatchx/cache/NoOpCatalogCacheService.java) + in-memory rate limiting.
- **Kafka/Redis Enabled:** Uses [`KafkaEventPublisher`](backend/src/main/java/com/dispatchx/outbox/service/KafkaEventPublisher.java) + `.DLT` error handler, and [`RedisCatalogCacheService`](backend/src/main/java/com/dispatchx/cache/RedisCatalogCacheService.java) (short-TTL store/product read caching, invalidated on writes; checkout always reads PostgreSQL directly).

---

## REST APIs (Phases 1–3)

- **Auth & Discovery:** `POST /api/v1/auth/register|login`, `GET /api/v1/auth/me`, `GET /api/v1/stores`, `GET /api/v1/stores/{id}/products`, `GET /api/v1/products`
- **Customer (`ROLE_CUSTOMER`):** `GET|POST|PUT|DELETE /api/v1/cart...`, `POST /api/v1/orders/checkout` (supports `Idempotency-Key`), `GET /api/v1/orders`, `GET /api/v1/orders/{id}`, `GET /api/v1/orders/{id}/status`, `POST /api/v1/orders/{id}/cancel`
- **Admin (`ROLE_ADMIN`):**
  - `GET /api/v1/admin/summary`
  - `GET|POST|PUT|PATCH /api/v1/admin/stores...`, `/api/v1/admin/products...`, `GET|PUT /api/v1/admin/inventory...`
  - `GET|PATCH /api/v1/admin/orders...`, `GET /api/v1/admin/payments...`
  - `POST /api/v1/admin/orders/{orderId}/assign-delivery`, `GET /api/v1/admin/deliveries`, `GET /api/v1/admin/deliveries/order/{orderId}`, `GET /api/v1/admin/delivery-partners`
  - `GET /api/v1/admin/outbox`, `POST /api/v1/admin/outbox/relay`, `POST /api/v1/admin/outbox/{id}/retry`
- **Delivery Partner (`ROLE_DELIVERY_PARTNER`):** `GET /api/v1/delivery/me`, `PATCH /api/v1/delivery/me/availability`, `GET /api/v1/delivery/assignments`, `PATCH /api/v1/delivery/assignments/{deliveryId}/status`

---

## Verified Test Results (Phase 3)

Command: `JAVA_HOME=/opt/homebrew/opt/openjdk@21 mvn -o -f backend/pom.xml test` — **28/28 passed (0 failures, 0 errors, 0 skipped)**

| Test Suite | Tests | Time | Coverage |
|---|---:|---:|---|
| `InventoryConcurrencyStressTest` | 4 | 14.01s | 50 concurrent buyers vs 10 units, 20 reverse-order overlapping carts, 10 same-customer concurrent checkouts, concurrent stock update + checkout |
| `IdempotencyIntegrationTest` | 3 | 2.70s | Replay on identical key, `409` on payload mismatch, 8 concurrent duplicate checkouts, deterministic failed retry |
| `DeliveryAssignmentConcurrencyTest` | 2 | 1.67s | Weighted Haversine assignment, partner ownership & lifecycle, 5 concurrent assignments vs 1 remaining slot |
| `OutboxAndOptionalInfraTest` | 4 | 9.73s | Atomic outbox persistence & lightweight relay, retry + `DEAD_LETTER`, Kafka wrapper + listener deduplication, rate limiter (`429`) |
| `CartAndOrderLifecycleIntegrationTest` | 4 | 5.04s | Cart pricing, checkout success/failure, stock restoration, multi-item rollback, customer isolation |
| `AuthAndSecurityIntegrationTest` | 4 | 1.16s | Registration, seeded logins, RBAC (`401`/`403`/`200`), store pagination |
| `CatalogAndInventoryIntegrationTest` | 1 | 0.19s | Store/product/inventory CRUD, validation, deactivation |
| `HaversineAndScoringTest` | 2 | 0.004s | Haversine distance accuracy & deterministic scoring |
| `OrderStatusTest` & `JwtServiceTest` | 4 | 0.008s | Order state machine & JWT claims/secret validation |

Frontend build (`npm --prefix frontend run build`): **Passed** (`506ms`, `274.39 kB` bundle).

---

## Running Locally

### Lightweight Mode (Recommended for 8 GB RAM — Postgres Only)
```bash
cp .env.example .env
docker compose up -d postgres
JAVA_HOME=/opt/homebrew/opt/openjdk@21 mvn -f backend/pom.xml spring-boot:run
npm --prefix frontend run dev
```

### Optional Redis / Kafka Profiles
```bash
# Enable Redis only
docker compose --profile redis up -d
REDIS_ENABLED=true JAVA_HOME=/opt/homebrew/opt/openjdk@21 mvn -f backend/pom.xml spring-boot:run

# Enable Kafka only
docker compose --profile kafka up -d
KAFKA_ENABLED=true JAVA_HOME=/opt/homebrew/opt/openjdk@21 mvn -f backend/pom.xml spring-boot:run
```

Demo password for all seeded users (`admin@dispatchx.io`, `customer@dispatchx.io`, `rohan@dispatchx.io`, `rider1@dispatchx.io`): **`DispatchX@123`**
