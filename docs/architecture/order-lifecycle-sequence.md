# DispatchX — Order Lifecycle & Orchestration Sequence

```mermaid
sequenceDiagram
    autonumber
    actor C as Customer (React UI)
    participant API as OrderController / IdempotencyService
    participant INV as InventoryService & OrderPersistenceService
    participant PAY as SimulatedPaymentGateway
    participant DB as PostgreSQL 17
    participant OUT as OutboxRelayScheduler
    participant DEL as DeliveryAssignmentService
    participant ML as FastAPI ETA Service (:8000)

    C->>API: POST /api/v1/orders/checkout (Idempotency-Key + JWT)
    API->>DB: Acquire/Validate IdempotencyRecord (SHA-256 request hash)
    API->>INV: reserveStockForCheckout (sorted productIds)
    INV->>DB: SELECT ... FOR UPDATE on inventory rows
    INV->>DB: Decrement available_quantity, create Order + OrderItems
    INV->>PAY: processPayment(simulatePaymentOutcome)

    alt Payment Succeeds
        PAY-->>INV: PaymentStatus.SUCCEEDED
        INV->>DB: Update Order -> PAYMENT_CONFIRMED, insert OutboxEvents (OrderCreated, InventoryReserved, PaymentCompleted)
        DB-->>API: Transaction Committed
        API-->>C: 201 Created (OrderResponse + PaymentSummary)
    else Payment Fails (FORCE_FAILURE)
        PAY-->>INV: PaymentStatus.FAILED
        INV->>DB: Release reserved stock, mark Order -> PAYMENT_FAILED, save OutboxEvent
        DB-->>API: Transaction Committed
        API-->>C: 201 Created (Order PAYMENT_FAILED + inventory restored)
    end

    OUT->>DB: Poll PENDING outbox_events -> Publish (In-Process or Kafka) -> PROCESSED

    Note over DEL,ML: Admin dispatches rider (PAYMENT_CONFIRMED / PREPARING / READY_FOR_PICKUP)
    DEL->>DB: Lock eligible DeliveryPartners & Score (distance 0.50 + workload 0.30 + avgEta 0.20)
    DEL->>ML: POST /predict-eta (distance, prep, workload, hour, day, partnerAvg, prepDelay)
    alt ML Available & Valid
        ML-->>DEL: 200 OK (predicted_duration_minutes, eta-rf-v1.0.0)
    else ML Timeout / 503 / Invalid
        DEL->>DEL: computeRuleBasedFallback (RULE_BASED_FALLBACK, rule-fallback-v1)
    end
    DEL->>DB: Save Delivery + EtaPrediction + DeliveryAssigned OutboxEvent

    Note over C,DB: Delivery partner advances status to DELIVERED
    DEL->>DB: Record actualDurationMinutes, predictionError, absoluteError -> Order DELIVERED
```
