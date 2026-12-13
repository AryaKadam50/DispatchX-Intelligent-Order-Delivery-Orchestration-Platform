# DispatchX — Portfolio & Interview Reference (`RESUME_PROJECT.md`)

## 1. Concise Project Summary (2 Lines)
**DispatchX** is a quick-commerce order and delivery orchestration platform built with **Java 21, Spring Boot 3.4.5, PostgreSQL 17, React/Vite, and Python FastAPI + Scikit-learn**, featuring transactional inventory locking, request-bound checkout idempotency, weighted rider dispatch, Transactional Outbox delivery, ML-based ETA forecasting, and a tool-calling AI Operations Assistant.  
Engineered as a lightweight, 8 GB RAM–friendly modular monolith with optional **Redis**, **Kafka**, **Prometheus/Grafana**, **k6** load tests, **Docker Compose**, **Kind Kubernetes**, and **GitHub Actions CI/CD**.

---

## 2. Three Strong Technical Resume Bullets
- **Engineered a concurrency-safe quick-commerce orchestration backend** in Java 21 / Spring Boot 3.4.5 / PostgreSQL 17 using deterministic `productId` lock ordering (`SELECT FOR UPDATE`), optimistic `@Version` guards, and SHA-256 `Idempotency-Key` constraints; verified zero overselling under 20-VU `k6` contention tests and `0.00%` error rates across 6,576 mixed requests (`p95 = 32.06 ms`, `191.59 req/s` locally).
- **Implemented a Transactional Outbox + weighted Haversine dispatch pipeline paired with a Scikit-learn ETA service** (`FastAPI`, `RandomForestRegressor` trained on 10,000 synthetic records: held-out MAE `1.63m`, R² `0.9566` vs Linear Regression MAE `1.94m`) with `1.5s/2.5s` HTTP timeouts, automatic rule-based fallback, and actual-vs-predicted error tracking upon delivery completion.
- **Built a read-only Spring AI Operations Assistant & full DevOps stack** exposing 11 parameterized `@Transactional(readOnly = true)` backend tools over JSON and SSE streaming with admin-ownership enforcement, deterministic offline mode, low-cardinality Micrometer/Prometheus metrics, 3 Grafana dashboards, non-root Docker/Kind K8s manifests, and test-gated GHCR CI/CD pipelines.

---

## 3. Architecture Decisions & Trade-Offs
| Decision | Rationale | Trade-Off |
|---|---|---|
| **Modular Monolith over Microservices** | Keeps inventory reservation, payment simulation, idempotency, and outbox persistence in one ACID PostgreSQL transaction without 2PC or cross-service latency on 8 GB RAM. | Harder to scale individual domain modules independently without extracting bounded contexts later via existing Outbox events. |
| **Separate Python FastAPI `ml-service` + Rule Fallback** | Uses native Scikit-learn/Joblib ecosystem while decoupling availability via bounded HTTP timeouts and `computeRuleBasedFallback`. | Adds a local HTTP hop (`~2–5ms` local) when ML is enabled; mitigated by `1.5s/2.5s` timeouts. |
| **Optional Redis & Kafka via Config Toggles** | Keeps single-command local development runnable with only PostgreSQL + Java (`8 GB RAM`), while proving distributed caching and Kafka + `.DLT` consumer patterns when enabled. | `dev` mode relies on JVM-local rate limiting and in-process outbox dispatch instead of multi-node distributed brokers. |
| **Synthetic ETA Dataset (10k rows)** | Enables reproducible end-to-end training/serving validation without proprietary courier GPS logs. | Evaluation metrics measure synthetic fidelity, **not** live traffic prediction accuracy. |

---

## 4. Five Challenging Engineering Problems Solved
1. **Deadlock-Free Multi-SKU Stock Reservation:** Concurrent orders containing overlapping cart items can deadlock under row locking (`Order A` locks SKU `1` then `2`; `Order B` locks `2` then `1`). **Solution:** Sort cart items by ascending `productId` before executing `SELECT ... FOR UPDATE`, paired with `@Version` and DB `CHECK (available_quantity >= 0)`.
2. **Concurrent Duplicate Checkout Races:** Two simultaneous identical clicks with the same `Idempotency-Key` can both pass a read-before-write check. **Solution:** Acquire an `IN_PROGRESS` row in a `REQUIRES_NEW` sub-transaction backed by PostgreSQL unique constraint `(customer_id, endpoint, idempotency_key)` + SHA-256 request body digest (`409` on tampered payload).
3. **Post-Rollback HTTP `502` During Kubernetes Rolling Updates:** During `kubectl rollout undo`, `kube-proxy` briefly routed traffic to the terminating pod after Spring Tomcat stopped accepting sockets. **Solution:** Combined `maxUnavailable: 0`, `/actuator/health` startup/readiness/liveness probes, and `lifecycle.preStop: sleep 5` in `k8s/05-backend.yaml`.
4. **Preventing AI Tool-Calling Prompt Injection & Cross-Admin Leaks:** Re-using an LLM assistant over operational data risks SQL execution, fabricated ETAs, or reading another admin's chat history. **Solution:** Enforced admin RBAC + `Async` SSE filter auth, per-admin `conversation.adminUserId` checks, `@Transactional(readOnly = true)` Spring Data `@Tool` methods with strict input sanitization, and a deterministic non-LLM fallback mode.
5. **Initial Frontend Bundle Bloat (`736.27 kB` monolithic JS):** Bundling Recharts synchronously inside `App.jsx` forced login/customer views to download 450 kB of SVG charting code. **Solution:** Route-level + tab-level `React.lazy` plus Vite `manualChunks` reduced initial load JS to `235.13 kB` uncompressed (`79.86 kB` gzip; entry chunk `9.79 kB`).

---

## 5. Strictly Measured Metrics (Honest Attribution)
- **Automated Tests:** Backend `39/39` JUnit/Spring Boot tests passing; Python ML `9/9` `pytest` passing; React/Vite build passing (`0` warnings).
- **Frontend Bundle Optimization:** Initial entry JS dropped from `736.27 kB` (`219.61 kB` gzip) to `9.79 kB` (`3.48 kB` gzip) entry + `235.13 kB` (`79.86 kB` gzip) total login-route JS (**68.1% reduction**), deferring `charts-vendor` (`450.46 kB`) to Admin ETA Analytics tab open.
- **k6 Local Benchmarks (Apple M2, 8 GB RAM, PostgreSQL 17.5):**
  - Mixed load (`2 -> 12 VUs`): `6,576` requests (`191.59 req/s`), `p50=4.16ms`, `p95=32.06ms`, `0.00%` HTTP failure rate.
  - Inventory contention (`20 VUs` racing on `stock=5`): `5` orders confirmed, `5` idempotent retries replayed, `15` cleanly rejected (`422`), `finalAvailable=0` (**0 oversold**).
- **Synthetic ETA Model (`10k` synthetic rows, `2k` held-out):** `RandomForestRegressor` MAE `1.6288m`, RMSE `2.0641m`, R² `0.9566` vs `LinearRegression` MAE `1.9376m`.

---

## 6. Potential Interview Questions & Answers
- **Q: Why use both `SELECT FOR UPDATE` and `@Version` on inventory?**  
  *A: `SELECT FOR UPDATE` prevents lost updates and serialized waits inside high-contention checkout batches, while `@Version` protects non-checkout optimistic update flows (like admin stock edits racing with reads) as defense-in-depth.*
- **Q: What happens if Kafka is off or `ml-service` crashes in production?**  
  *A: Orders still commit safely to PostgreSQL because `OutboxEvent` persistence happens inside the same local transaction (`InProcessEventPublisher` handles events when Kafka is disabled, or `OutboxRelayScheduler` retries up to 5 times before `DEAD_LETTER`). If `ml-service` times out (`1.5s/2.5s`), `EtaPredictionService` writes a transparent `RULE_BASED_FALLBACK` estimate so rider dispatch never blocks.*
- **Q: How do you prove your AI assistant isn't making up numbers?**  
  *A: All data lookups go through 11 typed `@Tool` methods with `readOnly = true`, strict ID/date/zone validation, explicit distinction between `predictionSource` and `actualDurationMinutes`, and automated integration tests verifying unknown order IDs and prompt-injection payloads against mocked responses.*
