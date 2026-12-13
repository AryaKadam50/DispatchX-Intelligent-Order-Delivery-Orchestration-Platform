# DispatchX — Delivery ETA Prediction & Evaluation Flow

```mermaid
flowchart LR
    ASSIGN["DeliveryAssignmentService.assignBestPartner(orderId)"] --> FEAT["Extract Prediction-Time Features: totalDistanceKm (Haversine partner->store + store->customer), storePrepTime, workloadRatio, activeDeliveriesCount, hourOfDay, dayOfWeek, partnerAvgMinutes, prepDelayMinutes"]

    FEAT --> CLIENT["EtaPredictionClient (1.5s connect / 2.5s read timeout)"]
    CLIENT -->|"HTTP POST /predict-eta"| FASTAPI["FastAPI (ml-service:8000)"]

    FASTAPI --> VALID["Pydantic Validation + Bundled Feature Order"]
    VALID --> RF["Scikit-learn RandomForestRegressor (artifacts/eta_model.joblib, v1.0.0)"]
    RF --> RESP["ML_SUCCESS (predicted_duration_minutes >= 4.0)"]

    RESP --> CHECK{"Finite & 0 < min <= 600 & non-blank modelVersion?"}
    CHECK -- Yes --> SAVE_ML["Save EtaPrediction (source = ML_SERVICE, model = eta-rf-v1.0.0)"]
    CLIENT -->|"Timeout / Connection Refused / 5xx"| SAVE_FB["EtaPredictionService.computeRuleBasedFallback() (source = RULE_BASED_FALLBACK, status = FALLBACK_TIMEOUT / FALLBACK_UNAVAILABLE)"]
    CHECK -- No --> SAVE_INV["Fallback (source = RULE_BASED_FALLBACK, status = FALLBACK_INVALID_RESPONSE)"]

    SAVE_ML --> PG[("PostgreSQL: eta_predictions")]
    SAVE_FB --> PG
    SAVE_INV --> PG

    DELIV["Delivery marked DELIVERED"] --> ACTUAL["Compute actualDurationMinutes = deliveredAt - assignedAt"]
    ACTUAL --> ERR["Store actualDurationMinutes, predictionErrorMinutes, absoluteErrorMinutes (original prediction immutable)"]
    ERR --> ADMIN["GET /api/v1/admin/eta/analytics -> MAE, Signed Error, ML vs Fallback Split, BarChart"]
```
