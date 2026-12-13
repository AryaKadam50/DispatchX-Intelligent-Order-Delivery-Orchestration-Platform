# DispatchX Live Demonstration Script (~10 Minutes, Zero Paid Keys)

This script walks through all 13 portfolio demonstration scenarios using **Docker Compose** or local dev processes without requiring any paid LLM API key or external cloud service.

---

## 0. Start the Stack
```bash
cp .env.example .env
docker compose --env-file .env up -d --build --wait
```
Open **`http://localhost`** (or `http://localhost:${FRONTEND_PORT:-80}`).  
Seeded credentials (password for every account: **`DispatchX@123`**):
- **Customer:** `customer@dispatchx.io`
- **Admin:** `admin@dispatchx.io`
- **Delivery Partner:** `rider1@dispatchx.io`

---

## Walkthrough Steps

### 1. Customer Login, Store Discovery & Cart Checkout
1. On `/login`, click the **Customer** demo pill (`customer@dispatchx.io`) and click **Sign In**.
2. Browse **DispatchX Dark Store - Bandra West**, inspect live PostgreSQL stock badges (`45 in stock`), and click **Add to Cart** on *Organic Whole Milk 1L* (`₹85.00`) and *Hass Avocados* (`₹220.00`).
3. Navigate to **Cart & Checkout**:
   - Note server-computed Subtotal, Delivery Fee, and visible **Idempotency-Key** badge.
   - Leave *Standard Success (`AUTO`)* selected and click **Place Order**.
4. You land on **Order Details (`/customer/orders/{id}?confirmed=true`)**:
   - Observe **PAYMENT_CONFIRMED**, payment reference `PAY-...`, reserved stock reduced in DB.
   *(Optional side demo: Go back, add an item, select **Simulate Payment Failure (`FORCE_FAILURE`)**, checkout -> observe `PAYMENT_FAILED` and verify stock is immediately restored!)*

### 2. Automatic Delivery Partner Assignment & ML ETA Prediction
5. Click **Sign Out**, click the **Admin** demo pill (`admin@dispatchx.io`), and **Sign In**.
6. In the **Orders** tab, find the `PAYMENT_CONFIRMED` order and click **Assign Rider**.
   - Banner confirms the winning rider (`Vikram Nair`) selected by lowest weighted Haversine/workload score.
   - The **ETA / Actual** cell updates immediately with predicted minutes and an **`ML`** badge (`ML_SERVICE` from `ml-service:8000`, `eta-rf-v1.0.0`).
7. Switch to **Deliveries & Fleet** -> inspect both the **Delivery Partners Fleet** table (utilization `1 / 3`) and the **Order Delivery Assignments** table showing `Distance`, `Score`, and full `Selection Explanation`.
8. Switch to **Outbox** -> confirm `OrderCreated`, `InventoryReserved`, `PaymentCompleted`, `DeliveryAssigned` events reached `PUBLISHED`.

### 3. Complete Delivery & Measure Prediction Error
9. **Sign Out**, sign in as **Delivery Partner** (`rider1@dispatchx.io`).
10. In **Active Deliveries**, click through **`Mark ACCEPTED`** -> **`Mark OUT_FOR_DELIVERY`** -> **`Mark DELIVERED`**.
    - Completed row moves cleanly to **Delivery History**.
11. Sign back in as **Admin** (or **Customer** -> Order Details) and inspect:
    - Order shows both **Predicted ETA** (`ML Model (eta-rf-v1.0.0)`) and **Actual Delivery Time** + **Abs Error**.
    - Open Admin **ETA Analytics** tab -> inspect **Observed MAE**, **Predicted vs. Actual Delivery Duration** Recharts BarChart, **Prediction Source Split** chart, and **Date / Source** filters.

### 4. AI Operations Assistant (`DEMO_DETERMINISTIC` without an API Key)
12. Open the **AI Assistant** tab in Admin Control Tower:
    - Verify the header badge and banner clearly show **`DEMO MODE: DEMO_DETERMINISTIC (No External LLM Key)`**.
    - Click suggested questions or ask:
      - *"What is the ETA for order #1?"*
      - *"Show me delayed orders in Bandra"*
      - *"Which delivery partners are overloaded?"*
      - *"Why was a partner assigned to order #1?"*
    - Observe the `Tools: ...` and `DEMO_DETERMINISTIC` audit tags under every assistant response, plus persisted conversation history on the left sidebar.

### 5. Failure Fallback Drill (ML Service Unavailable)
13. Simulate FastAPI outage cleanly:
```bash
docker compose stop ml-service
```
- Place another customer order -> as Admin click **Assign Rider**.
- Observe **ETA Analytics** & **Order Details** now explicitly display **`Rule Fallback (rule-fallback-v1)`** (`RULE_BASED_FALLBACK`), proving DispatchX stays available even when `ml-service` is down.
- Restore ML service and tear down when finished:
```bash
docker compose start ml-service
docker compose down -v
```
