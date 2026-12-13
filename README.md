# DispatchX — Intelligent Order & Delivery Orchestration Platform

DispatchX is a production-inspired quick-commerce order and delivery orchestration platform built with **Java 21**, **Spring Boot 3**, **PostgreSQL**, **React + Vite**, **Apache Kafka** (Transactional Outbox), **Redis**, **Python/FastAPI + Scikit-learn**, and **Spring AI**.

Designed specifically to run smoothly on an **8 GB RAM MacBook Air** via a lightweight development profile (`dev`) that requires zero external message brokers or local LLMs, while supporting full distributed infrastructure (`Kafka`, `Redis`, `Prometheus`, `Grafana`, `Kubernetes`) via optional modules and Docker Compose profiles.

---

## Architecture Overview

DispatchX is structured as a **modular monolith** with strict module boundaries (`auth`, `user`, `customer`, `store`, `product`, `inventory`, `order`, `payment`, `delivery`, `outbox`, `analytics`, `ai`), DTO isolation, Flyway schema versioning, and centralized error handling.

```
[ React + Vite Dashboard ]
           │  HTTPS / REST + JWT
           ▼
[ Spring Boot 3 Modular Monolith ] ──► [ PostgreSQL 17 (Flyway + Optimistic/Pessimistic Locks) ]
   ├── Auth & RBAC (JWT + BCrypt)
   ├── Stores, Catalog & Inventory
   ├── Orders, Cart & Simulated Payments (Phase 2)
   ├── Delivery Assignment & Outbox/Kafka (Phase 3)
   ├── ETA Client ──► [ FastAPI + Scikit-learn ML Service ] (Phase 4)
   └── AI Ops Assistant (Spring AI Tool Calling) (Phase 4)
```

---

## Implementation Phases

- [x] **Phase 1: Project Foundation** — Repository setup, Spring Boot 3.4.5 + Java 21, Flyway + PostgreSQL schema & seed data, JWT + BCrypt authentication, RBAC (`CUSTOMER`, `ADMIN`, `DELIVERY_PARTNER`), OpenAPI/Swagger, initial React + Vite UI.
- [ ] **Phase 2: Core Business Functionality** — Stores, products, inventory management, shopping cart, order placement, simulated payment gateway, order lifecycle state machine.
- [ ] **Phase 3: Advanced Backend Engineering** — Concurrent inventory locking tests, idempotency keys, weighted delivery partner assignment (Haversine), Transactional Outbox + Kafka + retries/DLQ, Redis caching/rate limiting.
- [ ] **Phase 4: AI & Machine Learning** — Synthetic dataset generation, Random Forest ETA model training/evaluation, FastAPI inference service + rule-based fallback, Spring AI Operations Assistant with read-only tool calling.
- [ ] **Phase 5: Frontend Dashboards** — Full Customer storefront/cart/tracking, Admin Control Tower + ETA analytics + AI Assistant chat, Delivery Partner console.
- [ ] **Phase 6: Testing & Observability** — Extended integration/concurrency/AI tests, Micrometer + Prometheus + Grafana, k6 load tests.
- [ ] **Phase 7: Deployment & CI/CD** — Dockerfiles, Docker Compose profiles, Kubernetes manifests, GitHub Actions, Jenkinsfile, final architecture diagrams.

---

## Phase 1: Implemented Features & Endpoints

### Database Schema (`V1__init_foundation.sql` & `V2__seed_foundation_data.sql`)
- `users` (`CUSTOMER`, `ADMIN`, `DELIVERY_PARTNER`)
- `customers` (zone, address, coordinates)
- `stores` (dark stores across Bandra, Lower Parel, Powai)
- `products` (SKU-unique per store)
- `inventory` (with `available_quantity >= 0`, `reserved_quantity >= 0`, and `@Version` optimistic lock column)
- `delivery_partners` (zone, GPS coordinates, `AVAILABLE`/`BUSY`/`OFFLINE`, workload capacity, rating, `@Version`)

### REST APIs (Phase 1)
- `POST /api/v1/auth/register` — Register a new customer (`201 Created`)
- `POST /api/v1/auth/login` — Authenticate as Customer, Admin, or Delivery Partner (`200 OK`)
- `GET /api/v1/auth/me` — Fetch authenticated user profile (`200 OK`)
- `GET /api/v1/stores` — Public dark store discovery (`?zone=Bandra`)
- `GET /api/v1/admin/summary` — Admin-only foundational metrics (`ROLE_ADMIN`)
- `GET /api/v1/delivery/me` — Delivery partner profile (`ROLE_DELIVERY_PARTNER`)
- `GET /swagger-ui.html` — Interactive OpenAPI documentation

### Demo Credentials (Seeded via Flyway)
Password for all demo accounts: **`DispatchX@123`**
- **Admin:** `admin@dispatchx.io`
- **Customer:** `customer@dispatchx.io` / `rohan@dispatchx.io`
- **Delivery Partners:** `rider1@dispatchx.io`, `rider2@dispatchx.io`, `rider3@dispatchx.io`

---

## Running Phase 1 Locally

### 1. Start PostgreSQL
Using Docker:
```bash
cp .env.example .env
docker compose up -d postgres
```
Or using your local PostgreSQL 17 instance (ensure database `dispatchx` and user `dispatchx` exist matching `.env.example`).

### 2. Run Spring Boot Backend
```bash
cd backend
JAVA_HOME=/opt/homebrew/opt/openjdk@21 mvn spring-boot:run
```
Backend runs on `http://localhost:8080` (Swagger UI at `http://localhost:8080/swagger-ui.html`).

### 3. Run React Frontend
```bash
cd frontend
npm install
npm run dev
```
Frontend runs on `http://localhost:5173`.

### 4. Run Backend Tests
```bash
cd backend
JAVA_HOME=/opt/homebrew/opt/openjdk@21 mvn test
```
