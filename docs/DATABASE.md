# DispatchX Database Design & Flyway Schema

DispatchX uses **PostgreSQL 17** managed via **Flyway** migrations (`backend/src/main/resources/db/migration/V1`–`V6`), with `spring.jpa.hibernate.ddl-auto=validate` guaranteeing entity-to-schema alignment at startup.

## Migration History
| Version | File | Scope |
|---|---|---|
| `V1` | `V1__init_foundation.sql` | `users`, `customers`, `stores`, `products`, `inventory`, `delivery_partners` |
| `V2` | `V2__seed_foundation_data.sql` | Seeded admin, 2 customers, 3 dark stores (Bandra, Lower Parel, Powai), 7 products + inventory, 3 delivery partners (`DispatchX@123`) |
| `V3` | `V3__orders_cart_payments.sql` | `carts`, `cart_items`, `orders`, `order_items`, `payments` |
| `V4` | `V4__phase3_reliability_delivery_outbox.sql` | `idempotency_records`, `deliveries`, `outbox_events`, `processed_events` |
| `V5` | `V5__eta_and_ai_assistant.sql` | `eta_predictions`, `ai_conversations`, `ai_messages` |
| `V6` | `V6__performance_indexes.sql` | Indexes on `orders(created_at DESC)`, `payments(created_at DESC)`, `eta_predictions(actual_duration_minutes)` |

---

## Entity-Relationship Overview

```mermaid
erDiagram
    users ||--o| customers : "1:0..1"
    users ||--o| delivery_partners : "1:0..1"
    users ||--o{ ai_conversations : "admin owns"
    ai_conversations ||--o{ ai_messages : contains

    stores ||--o{ products : stocks
    products ||--|| inventory : tracks
    customers ||--o| carts : owns
    carts ||--o{ cart_items : contains
    stores ||--o{ orders : fulfills
    customers ||--o{ orders : places
    orders ||--o{ order_items : contains
    orders ||--o| payments : settles
    orders ||--o| deliveries : dispatched_via
    delivery_partners ||--o{ deliveries : executes
    orders ||--o{ eta_predictions : estimates
    customers ||--o{ idempotency_records : deduplicates
```

---

## Critical Constraints & Locking Design

1. **Inventory Integrity (`inventory`):**
   - `CHECK (available_quantity >= 0)` and `CHECK (reserved_quantity >= 0)` enforce non-negativity in PostgreSQL itself even as a final safety net beyond application logic.
   - `version` column provides optimistic locking (`@Version`), combined with deterministic ascending `product_id` ordering + `SELECT ... FOR UPDATE` pessimistic row locks during checkout.
2. **Idempotent Checkout (`idempotency_records`):**
   - `CONSTRAINT uq_idempotency_customer_endpoint_key UNIQUE (customer_id, endpoint, idempotency_key)` guarantees only one request can insert an `IN_PROGRESS` lock row under concurrent submission races.
   - `request_hash` (`VARCHAR(64)` SHA-256 hex digest) detects payload tampering/reuse.
3. **Outbox & Consumer Idempotency (`outbox_events`, `processed_events`):**
   - `outbox_events.event_id` is globally unique (`UNIQUE`), and `processed_events` enforces `uq_processed_event_consumer UNIQUE (event_id, consumer_group)` so duplicate redeliveries are safely ignored.
4. **Immutable Prediction Records (`eta_predictions`):**
   - `predicted_duration_minutes`, `estimated_arrival_at`, `prediction_source` (`ML_SERVICE` | `RULE_BASED_FALLBACK`), and `model_version` are written at partner assignment time; delivery completion only populates `actual_duration_minutes`, `prediction_error_minutes`, and `absolute_error_minutes` without altering original predictions.
