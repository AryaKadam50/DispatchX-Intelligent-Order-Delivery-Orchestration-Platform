"""Tests for DispatchX ETA model training, loading, validation, and FastAPI inference."""

import json
from pathlib import Path
import pytest
from fastapi.testclient import TestClient

import app as ml_app
from app import ARTIFACTS_DIR, MODEL_PATH, app, load_model_bundle


def test_model_artifact_loads_and_evaluates_well():
    assert MODEL_PATH.exists(), "Run train_eta_model.py before running tests"
    bundle = load_model_bundle(MODEL_PATH)
    assert bundle["model_version"] == "eta-rf-v1.0.0"
    metrics = bundle["metrics"]
    assert metrics["dataset_records"] == 10000
    assert metrics["random_forest"]["r2"] > 0.80
    assert metrics["random_forest"]["mae"] < 2.0


def test_health_and_model_info_endpoints():
    with TestClient(app) as client:
        health = client.get("/health")
        assert health.status_code == 200
        assert health.json()["status"] == "UP"

        info = client.get("/model-info")
        assert info.status_code == 200
        data = info.json()
        assert data["model_version"] == "eta-rf-v1.0.0"
        assert "feature_importance" in data["metrics"]

        metrics_file = ARTIFACTS_DIR / "evaluation_metrics.json"
        assert metrics_file.exists()
        disk_metrics = json.loads(metrics_file.read_text(encoding="utf-8"))
        assert data["metrics"]["random_forest"] == disk_metrics["random_forest"]
        assert data["metrics"]["baseline_linear_regression"] == disk_metrics["baseline_linear_regression"]
        assert data["selected_model"] == disk_metrics["selected_model"]


def test_predict_eta_valid_and_monotonic_sensitivity():
    with TestClient(app) as client:
        short_trip = client.post("/predict-eta", json={
            "order_id": 101,
            "distance_km": 1.2,
            "store_prep_time_minutes": 8.0,
            "partner_workload_ratio": 0.0,
            "active_deliveries_count": 0,
            "hour_of_day": 10,
            "day_of_week": 2,
            "partner_avg_delivery_minutes": 15.0,
            "prep_delay_minutes": 0.0,
        })
        assert short_trip.status_code == 200
        short_body = short_trip.json()
        assert short_body["prediction_status"] == "ML_SUCCESS"
        assert 5.0 <= short_body["predicted_duration_minutes"] <= 60.0

        long_peak_trip = client.post("/predict-eta", json={
            "order_id": 102,
            "distance_km": 6.5,
            "store_prep_time_minutes": 15.0,
            "partner_workload_ratio": 1.0,
            "active_deliveries_count": 3,
            "hour_of_day": 19,
            "day_of_week": 5,
            "partner_avg_delivery_minutes": 20.0,
            "prep_delay_minutes": 5.0,
        })
        assert long_peak_trip.status_code == 200
        assert long_peak_trip.json()["predicted_duration_minutes"] > short_body["predicted_duration_minutes"]


@pytest.mark.parametrize(
    "overrides",
    [
        {"order_id": 0, "distance_km": -2.0, "partner_workload_ratio": 1.5, "hour_of_day": 25},
        {"distance_km": 55.0},
        {"prep_delay_minutes": -1.0},
        {"distance_km": "NaN"},
        {"partner_avg_delivery_minutes": "Infinity"},
    ],
)
def test_predict_eta_rejects_invalid_inputs(overrides):
    payload = {
        "order_id": 105,
        "distance_km": 2.5,
        "store_prep_time_minutes": 10.0,
        "partner_workload_ratio": 0.25,
        "active_deliveries_count": 1,
        "hour_of_day": 14,
        "day_of_week": 3,
        "partner_avg_delivery_minutes": 16.0,
        "prep_delay_minutes": 1.0,
    }
    payload.update(overrides)
    with TestClient(app) as client:
        bad = client.post("/predict-eta", json=payload)
        assert bad.status_code == 422


def test_missing_model_artifact_returns_degraded_and_503(monkeypatch, tmp_path):
    missing_path = tmp_path / "does_not_exist.joblib"
    monkeypatch.setattr(ml_app, "MODEL_PATH", missing_path)
    monkeypatch.setattr(ml_app, "_model_state", {})

    with TestClient(app) as client:
        health = client.get("/health")
        assert health.status_code == 200
        assert health.json() == {"status": "DEGRADED", "model_loaded": False}

        info = client.get("/model-info")
        assert info.status_code == 503

        pred = client.post("/predict-eta", json={
            "order_id": 201,
            "distance_km": 2.0,
            "store_prep_time_minutes": 10.0,
            "partner_workload_ratio": 0.2,
            "active_deliveries_count": 1,
            "hour_of_day": 12,
            "day_of_week": 2,
            "partner_avg_delivery_minutes": 16.0,
            "prep_delay_minutes": 0.0,
        })
        assert pred.status_code == 503

