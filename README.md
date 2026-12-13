# DispatchX — Intelligent Order & Delivery Orchestration Platform

> **An end-to-end quick-commerce order and delivery orchestration platform built with Java 21, Spring Boot 3.4.5, PostgreSQL 17, React/Vite, Python FastAPI + Scikit-learn, and Spring AI — engineered for transactional correctness under concurrency, event-driven dispatch reliability, and observable full-stack delivery.**

---

## Problem Statement

Modern quick-commerce fulfillment networks must coordinate inventory, payments, dispatch, and live ETA forecasting inside tight sub-20-minute delivery windows:
1. Prevent **SKU overselling** and **lock deadlocks** when concurrent shoppers check out overlapping baskets from shared dark-store inventory.
2. Guarantee **idempotent checkout** so client retries and duplicate requests never reserve stock or charge twice.
3. Dispatch optimal available **delivery partners** dynamically without exceeding active rider capacity.
4. Provide operational visibility and graceful resilience across downstream caches, message brokers, ML inference endpoints, and external LLM providers.

**DispatchX** implements this complete dark-store lifecycle using a clean **Spring Boot modular monolith** paired with a **FastAPI ML prediction service**, a **code-split React operations dashboard**, optional **Redis** and **Apache Kafka**, **Prometheus + Grafana** telemetry, **Docker Compose**, **Kubernetes** manifests, **k6** load tests, and **GitHub Actions CI/CD**.

---

## Product Screenshots

| Customer Storefront & Live Stock | Order Lifecycle & ML ETA Details |
|---|---|
| ![Customer Storefront](docs/screenshots/02-customer-storefront.png) | ![Order Details and ETA](docs/screenshots/03-order-details-eta.png) |

| Admin ETA Accuracy Analytics | Admin AI Operations Copilot |
|---|---|
| ![Admin ETA Analytics](docs/screenshots/04-admin-eta-analytics.png) | ![Admin AI Copilot](docs/screenshots/05-admin-ai-copilot.png) |

| Delivery Partner Console (Workload & Weighted Assignment) | Authentication & Role Access |
|---|---|
| ![Delivery Partner Console](docs/screenshots/06-delivery-partner-console.png) | ![Login Screen](docs/screenshots/01-login.png) |

---

## High-Level Architecture

```mermaid
flowchart LR
    WEB["React 18 + Vite SPA (Code-Split Chunks)"] -->|"/api/** & SSE"| NGINX["Nginx 1.27 (Port 80)"]
    NGINX --> API["Spring Boot 3.4.5 Modular Monolith (Port 8080)"]

    subgraph Core["Modular Monolith (Java 21)"]
        A["auth / user (JWT + BCrypt RBAC)"]
        B["store / product / inventory (SELECT FOR UPDATE + @Version)"]
        C["cart / order / payment / idempotency (SHA-256 lock)"]
        D["delivery (Haversine + weighted partner score)"]
        E["eta (FastAPI client + Rule-Based Fallback)"]
        F["ai (Spring AI 1.0.0 + 11 read-only @Tool methods)"]
        G["outbox (Transactional Outbox + Relay + DLT)"]
    end

    API --> Core
    Core -->|"Flyway V1-V6"| PG[("PostgreSQL 17")]
    E -->|"POST /predict-eta"| ML["FastAPI + RandomForest (Port 8000)"]
    F -->|"ChatClient"| LLM["OpenAI API | Deterministic Tool Mode"]
    Core -.->|"Optional Modules"| OPT["Redis 7 | Apache Kafka | Prometheus + Grafana"]
```

Detailed diagrams in [`docs/architecture/`](docs/architecture/high-level-architecture.md):
- [High-Level System Architecture](docs/architecture/high-level-architecture.md)
- [Order Lifecycle Sequence](docs/architecture/order-lifecycle-sequence.md)
- [Idempotency & Inventory Concurrency](docs/architecture/idempotency-and-concurrency.md)
- [ETA Prediction Flow](docs/architecture/eta-prediction-flow.md)
- [AI Operations Assistant Boundaries](docs/architecture/ai-operations-assistant.md)

---

## Core Engineering Highlights

- **Deadlock-Free Inventory Locking:** Checkouts sort basket `productId` values ascending before issuing `SELECT ... FOR UPDATE` row locks, reinforced by optimistic `@Version` columns and PostgreSQL `CHECK (available_quantity >= 0)` constraints. Failed payments cleanly release reserved stock within the transaction.
- **Database-Enforced Idempotency:** Checkouts accepting `Idempotency-Key` compute a SHA-256 request payload digest inside a `REQUIRES_NEW` unique-constraint record (`uq_idempotency_customer_endpoint_key`): identical retries replay the original response (`200`), mismatched payloads return `409 Conflict`, and concurrent duplicates serialize safely.
- **Weighted Delivery Partner Assignment:** Excludes `OFFLINE`, `BUSY`, and full-capacity riders, locks eligible candidates, calculates Haversine distance (`partner -> store` + `store -> customer`), and scores by `0.50 * distance + 0.30 * workload + 0.20 * historicalAvg` with full selection explanations saved per delivery.
- **Transactional Outbox & Event Streaming:** Order, inventory, payment, and delivery events commit atomically alongside domain rows and relay via exponential retry / `DEAD_LETTER` to either in-process handlers (`DEV` mode) or Apache Kafka + `.DLT` (`KAFKA_ENABLED=true`) with deduplicated consumer processing.
- **ML Delivery ETA Prediction:** Offline-trained Scikit-learn `RandomForestRegressor` (`eta-rf-v1.0.0`) served via FastAPI (`POST /predict-eta`) with `1500ms`/`2500ms` HTTP timeouts, response validation, deterministic rule-based fallback (`RULE_BASED_FALLBACK`), and actual-vs-predicted MAE analytics upon delivery completion.
- **Read-Only AI Operations Assistant:** Admin-only (`ROLE_ADMIN` on JSON & SSE) assistant powered by Spring AI with **11 `@Transactional(readOnly = true)` `@Tool` methods**, per-admin conversation ownership enforcement, regex parameter sanitization, prompt guard, and deterministic tool-backed demo mode when external API keys are not set.
- **Code-Split React Dashboard:** Role-based interfaces for Customers, Admins, and Delivery Partners featuring lazy-loaded routes and Recharts panels (`-68.1%` initial JS payload: `736.27 kB` -> `235.13 kB`), accessible confirmation modals, date/source filters, and live SSE chat streaming.

---

## Technology Stack

| Layer | Technologies |
|---|---|
| **Backend** | Java 21, Spring Boot 3.4.5, Spring Web, Spring Data JPA, Spring Security (JWT + BCrypt), Flyway, Springdoc OpenAPI |
| **Database & Messaging** | PostgreSQL 17, Redis 7 (optional catalog cache & rate limit), Apache Kafka (optional Transactional Outbox relay & DLT) |
| **AI & ML** | Python 3.12, FastAPI, Scikit-learn, Pandas, NumPy, Joblib, Spring AI 1.0.0 (`OpenAI` + read-only `@Tool` calling) |
| **Frontend** | React 18, Vite 5, React Router 6, Axios, Recharts |
| **Observability & Load** | Spring Boot Actuator, Micrometer, Prometheus, Grafana (3 dashboards), structured JSON logging + `X-Correlation-ID`, `k6` |
| **Containers & CI/CD** | Multi-stage Dockerfiles, Nginx, Docker Compose, Kubernetes (`StatefulSet` PVC, probes, rolling updates), GitHub Actions CI & GHCR CD |

---

## Documentation Index

| Document | Description |
|---|---|
| [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md) | Package breakdown, order state machine, delivery scoring, outbox design |
| [`docs/API.md`](docs/API.md) | Complete REST API endpoints, headers, RBAC matrix, ML & Actuator routes |
| [`docs/DATABASE.md`](docs/DATABASE.md) | Flyway `V1`–`V6` schema evolution, ER diagram, constraints, indexes |
| [`docs/ML_METHODOLOGY.md`](docs/ML_METHODOLOGY.md) | Feature engineering, zero-leakage split, model metrics, fallback rules |
| [`docs/AI_ASSISTANT.md`](docs/AI_ASSISTANT.md) | Spring AI read-only tools, deterministic vs LLM mode, security model |
| [`docs/TESTING.md`](docs/TESTING.md) | Automated JUnit/pytest coverage, k6 contention & throughput benchmarks |
| [`docs/DEPLOYMENT.md`](docs/DEPLOYMENT.md) | Docker Compose, Kubernetes (Kind) manifests, GitHub Actions & GHCR guide |
| [`docs/DEMO_SCRIPT.md`](docs/DEMO_SCRIPT.md) | Step-by-step live walkthrough across all customer, partner, and admin flows |
| [`docs/RESUME_PROJECT.md`](docs/RESUME_PROJECT.md) | Architecture decisions, engineering challenges solved, measured metrics |

---

## Quick Start & Demo Credentials

### Option 1: Docker Compose (Recommended Full Stack)
```bash
cp .env.example .env
docker compose --env-file .env up -d --build --wait
# Optional infrastructure profiles: --profile monitoring | --profile redis | --profile kafka
```
- **Web Application:** `http://localhost` (override host port via `FRONTEND_PORT=18088` if port `80` is busy)
- **Swagger UI (Backend API):** `http://localhost:8080/swagger-ui.html`
- **FastAPI ML Docs:** `http://localhost:8000/docs`

### Option 2: Direct Service Startup
```bash
cp .env.example .env
docker compose up -d postgres

# Optional FastAPI ML service (backend uses rule-based fallback automatically if stopped)
PYTHONPATH=ml-service ml-service/.venv/bin/uvicorn app:app --host 127.0.0.1 --port 8000

# Backend & Frontend
JAVA_HOME=/opt/homebrew/opt/openjdk@21 mvn -f backend/pom.xml spring-boot:run
npm --prefix frontend run dev
```
Frontend dev server runs at `http://localhost:5173`.

### Option 3: Kubernetes Deployment
Complete manifest deployment, rolling update, scaling, and rollback instructions are documented in [`docs/DEPLOYMENT.md`](docs/DEPLOYMENT.md) (`k8s/00-namespace.yaml` – `k8s/07-kind-cluster.yaml`).

### Seeded Demo Accounts (Password: **`DispatchX@123`**)
| Role | Email | Key Capabilities |
|---|---|---|
| `CUSTOMER` | `customer@dispatchx.io` / `rohan@dispatchx.io` | Browse dark stores, live cart/checkout, idempotent retry, order tracking & cancellation |
| `ADMIN` | `admin@dispatchx.io` | Operations Control Tower, rider dispatch, catalog/stock CRUD, outbox relay, ETA charts, AI Assistant |
| `DELIVERY_PARTNER` | `rider1@dispatchx.io`, `rider2@dispatchx.io`, `rider3@dispatchx.io` | Toggle shift availability, view capacity workload & selection score, advance deliveries |

---

## Verification, ML Metrics & Load Benchmarks

### Run Automated Checks
```bash
JAVA_HOME=/opt/homebrew/opt/openjdk@21 mvn -o -f backend/pom.xml test        # 39 JUnit/Spring Boot tests
PYTHONPATH=ml-service ml-service/.venv/bin/pytest -v ml-service/tests       # 9 FastAPI/ML tests
npm --prefix frontend run build                                             # Production Vite build
```

### ETA Model Evaluation (`ml-service/artifacts/evaluation_metrics.json` — Held-Out 2,000 Test Rows)
| Model | MAE (min) | RMSE (min) | R² | Selected |
|---|---:|---:|---:|:---:|
| Baseline (`LinearRegression` + `StandardScaler`) | 1.9376 | 2.4594 | 0.9384 | No |
| Primary (`RandomForestRegressor`, 80 trees, depth 12) | **1.6288** | **2.0641** | **0.9566** | **Yes (`eta-rf-v1.0.0`)** |

*Evaluated offline on 10,000 synthetic training/test records (`random_seed=42`) to validate zero-leakage feature engineering and model serving behavior.*

### k6 Load & Contention Benchmarks (PostgreSQL 17.5)
| Scenario | Workload | Throughput | p50 Latency | p95 Latency | p99 Latency | Failure Rate |
|---|---|---:|---:|---:|---:|---:|
| [`smoke.js`](load-tests/smoke.js) | 2 VUs (12s) | 81.92 req/s | 5.01 ms | 20.58 ms | — | **0.00%** |
| [`inventory-contention.js`](load-tests/inventory-contention.js) | 20 VUs racing on stock=5 | 32.20 req/s | 75.23 ms | 117.35 ms | 159.89 ms | **0.00%** (excl. expected `422`) |
| [`load.js`](load-tests/load.js) | 2 → 12 VUs (33s mixed) | 191.59 req/s | 4.16 ms | 32.06 ms | 90.81 ms | **0.00%** |
| [`stress.js`](load-tests/stress.js) | 4 → 24 VUs (35s) | 137.75 req/s | 16.12 ms | 434.54 ms | 631.00 ms | **0.00%** |
