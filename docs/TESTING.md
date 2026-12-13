# DispatchX Testing & Benchmark Methodology

## 1. Automated Test Suites

| Layer | Suite Count / Scope | Command |
|---|---|---|
| Backend (Java 21 + Spring Boot Test + JUnit 5 + Mockito) | **39 tests** across 12 test classes | `JAVA_HOME=/opt/homebrew/opt/openjdk@21 mvn -o -f backend/pom.xml test` |
| Python ML Service (`pytest`) | **9 tests** in `ml-service/tests/test_ml_service.py` | `PYTHONPATH=ml-service ml-service/.venv/bin/pytest -v ml-service/tests` |
| Frontend Build Verification | Vite 5 production bundle + chunk check | `npm --prefix frontend run build` |

### Covered Backend Test Classes (`backend/src/test/java/com/dispatchx/`)
- `auth/AuthAndSecurityIntegrationTest` & `auth/security/JwtServiceTest`: Registration, login, BCrypt verification, role isolation (`403 Forbidden`), JWT validation.
- `catalog/CatalogAndInventoryIntegrationTest`: Store activation/deactivation, product search, stock checks.
- `order/CartAndOrderLifecycleIntegrationTest` & `order/entity/OrderStatusTest`: Server-side cart totals, checkout stock reservation, simulated payment failure stock restoration, state-machine illegal transition rejection, customer isolation.
- `concurrency/InventoryConcurrencyStressTest`: Multi-threaded parallel checkouts racing on limited stock and multi-item overlapping baskets -> asserts zero overselling, zero negative stock, and clean rollbacks.
- `idempotency/IdempotencyIntegrationTest`: Identical retry replay (`200`), payload tamper conflict (`409`), concurrent duplicate checkout handling.
- `delivery/DeliveryAssignmentConcurrencyTest` & `delivery/service/HaversineAndScoringTest`: Haversine math, weighted partner selection explanation, concurrent assignment capacity limits.
- `outbox/OutboxAndOptionalInfraTest`: Outbox persistence in transaction, scheduled relay, retry backoff, dead-letter handling, duplicate consumer deduplication, Redis/Kafka disabled mode.
- `eta/EtaPredictionIntegrationTest`: ML response persistence, invalid/unavailable ML fallback (`RULE_BASED_FALLBACK`), actual duration recording upon `DELIVERED`, MAE calculation.
- `ai/AiAssistantIntegrationTest`: Admin-only RBAC across JSON & SSE endpoints, conversation ownership enforcement (`403`), missing/invalid order IDs, prompt injection resistance, deterministic demo mode without API keys, mocked LLM error fallback.
- `observability/ObservabilityIntegrationTest`: Low-cardinality Micrometer counters/histograms, `/actuator/prometheus` scrape-token protection, `X-Correlation-ID` propagation & log safety.

### Covered Python ML Tests (`ml-service/tests/test_ml_service.py`)
- Artifact loading & held-out metric thresholds (`evaluation_metrics.json`).
- `GET /health` & `GET /model-info`.
- `POST /predict-eta` sensitivity check (higher distance / active deliveries yields longer ETA).
- Pydantic validation bounds (`422` for negative distance, invalid hours, out-of-range workload).
- Degraded `/health` and HTTP `503` behavior when model artifact is missing.

---

## 2. k6 Load & Contention Benchmarks

All benchmarks were recorded honestly against native **PostgreSQL 17.5**, **JVM `-Xmx512m` (`dev,observability`)**, HikariCP `maximum-pool-size=15`, on **Apple M2 MacBook Air (8 GB RAM)** with `RATE_LIMIT_ENABLED=false` during throughput runs:

| Script | Workload | Throughput | p50 | p95 | p99 | Failures | Verified Outcomes |
|---|---|---:|---:|---:|---:|---:|---|
| `load-tests/smoke.js` | 2 VUs (12s) | 81.92 req/s | 5.01 ms | 20.58 ms | — | 0.00% | 1,033/1,033 checks passed; idempotent replay verified |
| `load-tests/inventory-contention.js` | 20 VUs racing on stock=5 | 32.20 req/s | 75.23 ms | 117.35 ms | 159.89 ms | 0.00% (excl. expected `422`) | 5 confirmed, 5 idempotent retries replayed, 15 rejected (`422`), `finalAvailable=0`, 0 oversold, 0 `5xx` |
| `load-tests/load.js` | 2 → 12 VUs (33s mixed) | 191.59 req/s | 4.16 ms | 32.06 ms | 90.81 ms | 0.00% | 608/608 (100%) checkouts succeeded |
| `load-tests/stress.js` | 4 → 24 VUs (35s) | 137.75 req/s | 16.12 ms | 434.54 ms | 631.00 ms | 0.00% | 1,028/1,028 checkouts succeeded; pool queuing visible (`hikari max acquire=209ms`) |

### Failure Drills Executed Live
- **ML Service Down / Stopped:** Checked out order `DX-E1CB3F12` in Docker Compose with `ml-service` stopped -> backend transparently recorded `RULE_BASED_FALLBACK` (`FALLBACK_TIMEOUT`, `13.16m`) without blocking order dispatch.
- **PostgreSQL Stopped & Restarted:** Live drill observed `/actuator/health` transition to `503 DOWN` (`SERVER_ERROR` metric + structured JSON error logs) and recover cleanly to `200 UP` once PostgreSQL came back online.
