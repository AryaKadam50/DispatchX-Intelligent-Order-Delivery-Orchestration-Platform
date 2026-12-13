# DispatchX — Delivery ETA Prediction ML Methodology

## 1. Problem Framing & Zero-Leakage Guarantee
DispatchX predicts **total end-to-end delivery duration (minutes)** at the exact moment a delivery partner is assigned (`DeliveryAssignmentService.assignBestPartner`). Every input feature is strictly computable **prior to rider departure**:

| Feature | Extraction Source in Spring Boot | Range / Type |
|---|---|---|
| `distance_km` | Haversine sum: `partner -> store` + `store -> customer` | `> 0.0, <= 50.0` |
| `store_prep_time_minutes` | `Store.avgPrepTimeMinutes` configured per dark store | `1.0 .. 120.0` |
| `partner_workload_ratio` | `activeDeliveriesCount / maxActiveDeliveries` | `0.0 .. 1.0` |
| `active_deliveries_count` | Locked `DeliveryPartner.activeDeliveriesCount` | `0 .. 10` |
| `hour_of_day` | UTC assignment timestamp hour | `0 .. 23` |
| `day_of_week` | UTC assignment weekday (`Mon=0 .. Sun=6`) | `0 .. 6` |
| `partner_avg_delivery_minutes` | Historical rolling average on `DeliveryPartner` | `5.0 .. 120.0` |
| `prep_delay_minutes` | `max(0.0, elapsed_since_order_created - store_prep_time_minutes)` at assignment time | `0.0 .. 60.0` |

Post-assignment events (actual traffic jams, rider wait time after arrival, customer unavailability) are excluded from the feature vector to eliminate target leakage.

---

## 2. Dataset & Offline Training Pipeline (`ml-service/train_eta_model.py`)
- **Dataset:** **10,000** reproducible synthetic records (`random_seed = 42`, saved to `ml-service/data/eta_synthetic_10k.csv`).
- **Train/Test Split:** **80% / 20%** (`8,000` training records / `2,000` held-out test records, `random_state = 42`).
- **Preprocessing Leakage Prevention:** `StandardScaler` for the baseline model is wrapped inside a Scikit-learn `Pipeline` and fit **exclusively on `X_train`**.
- **Artifact Serialization:** Winning estimator + exact feature column ordering + metrics metadata bundled into `ml-service/artifacts/eta_model.joblib` via `joblib`. The FastAPI service loads this bundle once on startup via lifespan hooks and never retrains on incoming order requests.

---

## 3. Held-Out Test Set Evaluation (`ml-service/artifacts/evaluation_metrics.json`)

| Estimator | MAE (min) | RMSE (min) | R² | Selected |
|---|---:|---:|---:|:---:|
| Baseline (`LinearRegression` + `StandardScaler`) | 1.9376 | 2.4594 | 0.9384 | No |
| Primary (`RandomForestRegressor`, 80 trees, depth 12) | **1.6288** | **2.0641** | **0.9566** | **Yes (`eta-rf-v1.0.0`)** |

**Random Forest Feature Importances:**
1. `distance_km`: `0.7205`
2. `store_prep_time_minutes`: `0.0857`
3. `active_deliveries_count`: `0.0593`
4. `partner_workload_ratio`: `0.0548`
5. `hour_of_day`: `0.0428`
6. `prep_delay_minutes`: `0.0275`
7. `partner_avg_delivery_minutes`: `0.007`
8. `day_of_week`: `0.0024`

> **Synthetic Dataset Disclaimer:** Because `eta_synthetic_10k.csv` was generated synthetically with structured signal-to-noise relationships, the held-out R² (`0.9566`) and MAE (`1.6288m`) validate the **data pipeline, leakage controls, serialization, and FastAPI inference integration**. They must **not** be interpreted as real-world courier arrival accuracy until retrained on historical telemetry.

---

## 4. Production Resilience & Actual-vs-Predicted Feedback Loop
1. **Bounded HTTP Client (`EtaPredictionClient`):** `1500ms` connect timeout, `2500ms` read timeout, finite numeric check (`0 < predicted_duration_minutes <= 600`), non-blank `model_version` check.
2. **Deterministic Fallback (`EtaPredictionService.computeRuleBasedFallback`):** On `FALLBACK_UNAVAILABLE`, `FALLBACK_TIMEOUT`, or `FALLBACK_INVALID_RESPONSE`, Spring Boot calculates a peak-aware deterministic estimate (`predictionSource = RULE_BASED_FALLBACK`, `modelVersion = rule-fallback-v1`) so dispatch never stalls.
3. **Immutable Audit & Error Calculation:** When an order reaches `DELIVERED`, `actualDurationMinutes` is computed from `delivery.assignedAt` (falling back to `order.createdAt`) -> `deliveredAt`, populating `predictionErrorMinutes` and `absoluteErrorMinutes` while leaving original `predictedDurationMinutes` untouched.
