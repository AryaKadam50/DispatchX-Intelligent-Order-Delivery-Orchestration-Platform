# DispatchX REST API Reference

Base URL: `/api/v1` (via Nginx reverse proxy in Docker/K8s or `http://localhost:8080/api/v1` locally).  
Interactive Swagger UI: `http://localhost:8080/swagger-ui.html` (OpenAPI spec at `/v3/api-docs`).

All responses wrap payloads in `ApiResponse<T>`:
```json
{
  "success": true,
  "message": "...",
  "data": { ... },
  "timestamp": "2026-12-14T..."
}
```

---

## 1. Authentication (`/api/v1/auth`)
| Method | Path | Auth | Description |
|---|---|---|---|
| `POST` | `/auth/register` | Public | Register a `CUSTOMER` account (BCrypt password + Customer profile) |
| `POST` | `/auth/login` | Public | Authenticate any role (`CUSTOMER`, `ADMIN`, `DELIVERY_PARTNER`) -> returns HS256 JWT |
| `GET` | `/auth/me` | Authenticated | Return current authenticated user profile |

---

## 2. Public Catalog (`/api/v1/stores`, `/api/v1/products`)
| Method | Path | Auth | Description |
|---|---|---|---|
| `GET` | `/stores` | Authenticated/Customer-open per SecurityConfig | Paginated list of active dark stores (`?zone=Bandra&page=0&size=20`) |
| `GET` | `/stores/{storeId}` | Open catalog | Dark store details |
| `GET` | `/stores/{storeId}/products` | Open catalog | Paginated active products for store (`?q=&category=&page=0&size=30`) |
| `GET` | `/products` | Open catalog | Search active products across stores |
| `GET` | `/products/{productId}` | Open catalog | Individual product details & live stock indicator |

---

## 3. Customer Cart & Orders (`/api/v1/cart`, `/api/v1/orders`)
Requires `ROLE_CUSTOMER`. Customers can strictly read/modify only their own cart and orders.

| Method | Path | Headers / Query | Description |
|---|---|---|---|
| `GET` | `/cart` | `Authorization: Bearer <jwt>` | Retrieve customer cart with server-computed subtotal, delivery fee (free >= ₹499), and stock validation issues |
| `POST` | `/cart/items` | Body: `{ productId, quantity }` | Add item (enforces single store per cart) |
| `PUT` | `/cart/items/{productId}` | Body: `{ quantity }` | Update item quantity |
| `DELETE` | `/cart/items/{productId}` | — | Remove single item |
| `DELETE` | `/cart` | — | Clear entire cart |
| `POST` | `/orders/checkout` | Optional `Idempotency-Key`, Body: `{ deliveryAddress, deliveryZone, paymentMethod, simulatePaymentOutcome }` | Atomic inventory reservation (`SELECT FOR UPDATE`), simulated payment (`AUTO`/`FORCE_SUCCESS`/`FORCE_FAILURE`), order creation, outbox emit |
| `GET` | `/orders` | `?page=0&size=30` | Customer order history with latest ETA summary |
| `GET` | `/orders/{orderId}` | — | Detailed order receipt, items, payment summary, ETA prediction |
| `GET` | `/orders/{orderId}/status` | — | Lightweight live status + ETA polling payload |
| `POST` | `/orders/{orderId}/cancel` | `?reason=...` | Cancel valid non-terminal order and restore reserved inventory |

---

## 4. Delivery Partner Console (`/api/v1/delivery`)
Requires `ROLE_DELIVERY_PARTNER`. Partners can strictly inspect and update only deliveries assigned to themselves.

| Method | Path | Body | Description |
|---|---|---|---|
| `GET` | `/delivery/me` | — | Fetch partner profile, active workload, rating, avg delivery time |
| `PATCH` | `/delivery/me/availability` | `{ availabilityStatus: "AVAILABLE" \| "OFFLINE" }` | Toggle partner availability |
| `GET` | `/delivery/assignments` | — | List assigned & historical deliveries for authenticated partner |
| `PATCH` | `/delivery/assignments/{deliveryId}/status` | `{ status: "ACCEPTED" \| "OUT_FOR_DELIVERY" \| "DELIVERED" }` | Advance delivery workflow; `DELIVERED` triggers actual duration & ETA error calculation |

---

## 5. Admin Operations (`/api/v1/admin`)
Requires `ROLE_ADMIN`.

### Overview, Catalog & Inventory
- `GET /admin/summary` — Platform KPIs (users, active stores, products, riders, orders, revenue, outbox counts, Kafka/Redis toggle flags)
- `GET|POST /admin/stores`, `PUT /admin/stores/{storeId}`, `PATCH /admin/stores/{storeId}/activate|deactivate`
- `GET|POST /admin/products`, `PUT /admin/products/{productId}`, `PATCH /admin/products/{productId}/activate|deactivate`
- `GET /admin/inventory`, `PUT /admin/inventory/{productId}` (`{ availableQuantity, lowStockThreshold }`)

### Orders, Payments, Deliveries & Outbox
- `GET /admin/orders`, `GET /admin/orders/{orderId}`, `PATCH /admin/orders/{orderId}/status`
- `POST /admin/orders/{orderId}/assign-delivery` — Weighted partner selection + ML/fallback ETA prediction
- `GET /admin/deliveries`, `GET /admin/deliveries/order/{orderId}`, `GET /admin/delivery-partners`
- `GET /admin/payments`, `GET /admin/payments/order/{orderId}`
- `GET /admin/outbox`, `POST /admin/outbox/relay`, `POST /admin/outbox/{outboxId}/retry`

### ETA Analytics & AI Assistant
- `GET /admin/eta/analytics` — Prediction counts (`ML_SERVICE` vs `RULE_BASED_FALLBACK`), MAE, signed error, `actualVsPredicted` points
- `GET /admin/eta/orders/{orderId}/history`, `POST /admin/eta/orders/{orderId}/recalculate`
- `GET /admin/ai/status` — Active mode (`DEMO_DETERMINISTIC` vs live LLM), configured model, suggested prompts
- `POST|GET /admin/ai/conversations`, `GET|DELETE /admin/ai/conversations/{conversationId}`
- `POST /admin/ai/chat`, `POST /admin/ai/chat/stream` (`text/event-stream` emitting `chunk` and `done` events)

---

## 6. FastAPI ML Service (`http://localhost:8000`) & Observability (`/actuator`)
- `GET /health` — Model load readiness (`UP` / `DEGRADED`)
- `GET /model-info` — Model version (`eta-rf-v1.0.0`), selected estimator, feature names, evaluation metrics
- `POST /predict-eta` — Predict delivery duration in minutes (`order_id`, `distance_km`, `store_prep_time_minutes`, `partner_workload_ratio`, `active_deliveries_count`, `hour_of_day`, `day_of_week`, `partner_avg_delivery_minutes`, `prep_delay_minutes`)
- `GET /actuator/health`, `GET /actuator/info` — Public health/info
- `GET /actuator/prometheus` *(enabled when `observability` profile is active)* — Protected by `ROLE_ADMIN` JWT or `PROMETHEUS_SCRAPE_TOKEN`
