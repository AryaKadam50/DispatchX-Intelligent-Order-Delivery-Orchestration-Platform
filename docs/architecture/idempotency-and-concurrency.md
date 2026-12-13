# DispatchX — Idempotency & Inventory Concurrency Control

```mermaid
flowchart TD
    REQ["Incoming Checkout Request (POST /api/v1/orders/checkout)"] --> HASKEY{"Idempotency-Key Header Present?"}
    HASKEY -- No --> PROC["Proceed directly into Pessimistic Checkout Transaction"]
    HASKEY -- Yes --> HASH["Compute SHA-256 Payload Fingerprint (deliveryAddress + zone + method + outcome + cart snapshot)"]

    HASH --> INSERT["REQUIRES_NEW Insert into idempotency_records (uq_idempotency_customer_endpoint_key)"]
    INSERT -->|"Inserted IN_PROGRESS"| PROC
    INSERT -->|"Unique Constraint Collision"| LOOKUP["Fetch Existing IdempotencyRecord"]

    LOOKUP --> HASHMATCH{"request_hash == incoming fingerprint?"}
    HASHMATCH -- No --> ERR409["Return 409 Conflict (Payload mismatch for reused Idempotency-Key)"]
    HASHMATCH -- Yes --> STATE{"Existing Record Status?"}
    STATE -- COMPLETED --> REPLAY["Return Stored Original Response (200 OK Replay)"]
    STATE -- IN_PROGRESS --> CONC409["Return 409 Conflict (Concurrent checkout already running)"]
    STATE -- FAILED --> ERRRETRY["Allow safe retry or return failure semantics"]

    PROC --> SORT["Sort Cart Items Deterministically by productId ASC (Deadlock Prevention)"]
    SORT --> LOCK["SELECT inventory rows FOR UPDATE (PostgreSQL Row-Level Lock)"]
    LOCK --> CHECK{"available_quantity >= requested quantity?"}
    CHECK -- No --> ROLLBACK["Throw BusinessRuleException (422) -> Full Tx Rollback + ZERO Negative Stock"]
    CHECK -- Yes --> DEC["Atomic Decrement available_quantity += reserved_quantity + @Version"]
    DEC --> COMMIT["Commit Order + Payment + OutboxEvent + IdempotencyRecord = COMPLETED"]
```

## Concurrency Guarantees Verified by Automated Stress Tests
- **Deadlock Avoidance:** Sorting product IDs ascending before issuing `SELECT ... FOR UPDATE` guarantees a total lock acquisition order across concurrent multi-item checkouts (`InventoryConcurrencyStressTest`: 50 concurrent threads, overlapping baskets).
- **Optimistic + Pessimistic Defense:** PostgreSQL row locks serialize concurrent reservations on the same SKU, while `@Version` guards against lost updates across read-modify-write paths.
- **Unique Constraint Idempotency:** `uq_idempotency_customer_endpoint_key (customer_id, endpoint, idempotency_key)` prevents concurrent duplicate clicks from racing past application-level checks.
