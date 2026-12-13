"""Lightweight FastAPI inference service for DispatchX Delivery ETA Prediction."""

from __future__ import annotations

from contextlib import asynccontextmanager
from pathlib import Path
from typing import Any

import joblib
import pandas as pd
from fastapi import FastAPI, HTTPException
from pydantic import BaseModel, Field

ARTIFACTS_DIR = Path(__file__).resolve().parent / "artifacts"
MODEL_PATH = ARTIFACTS_DIR / "eta_model.joblib"

_model_state: dict[str, Any] = {}


def load_model_bundle(path: Path = MODEL_PATH) -> dict[str, Any]:
    if not path.exists():
        raise FileNotFoundError(f"Trained ETA model not found at {path}. Run train_eta_model.py first.")
    bundle = joblib.load(path)
    return bundle


@asynccontextmanager
async def lifespan(_: FastAPI):
    if MODEL_PATH.exists():
        _model_state["bundle"] = load_model_bundle(MODEL_PATH)
    yield
    _model_state.clear()


app = FastAPI(
    title="DispatchX ETA Prediction Service",
    version="1.0.0",
    description="Machine Learning inference service for quick-commerce delivery ETA prediction",
    lifespan=lifespan,
)


class EtaPredictionRequest(BaseModel):
    order_id: int = Field(..., ge=1, description="DispatchX order ID")
    distance_km: float = Field(..., gt=0.0, le=50.0, description="Store-to-customer + partner distance in km")
    store_prep_time_minutes: float = Field(..., ge=1.0, le=120.0)
    partner_workload_ratio: float = Field(..., ge=0.0, le=1.0)
    active_deliveries_count: int = Field(..., ge=0, le=10)
    hour_of_day: int = Field(..., ge=0, le=23)
    day_of_week: int = Field(..., ge=0, le=6)
    partner_avg_delivery_minutes: float = Field(..., ge=5.0, le=120.0)
    prep_delay_minutes: float = Field(default=0.0, ge=0.0, le=60.0)


class EtaPredictionResponse(BaseModel):
    order_id: int
    predicted_duration_minutes: float
    model_version: str
    selected_model: str
    prediction_status: str


def get_bundle() -> dict[str, Any]:
    if "bundle" not in _model_state:
        try:
            _model_state["bundle"] = load_model_bundle(MODEL_PATH)
        except FileNotFoundError as exc:
            raise HTTPException(status_code=503, detail=str(exc)) from exc
    return _model_state["bundle"]


@app.get("/health")
def health() -> dict[str, Any]:
    loaded = "bundle" in _model_state or MODEL_PATH.exists()
    return {
        "status": "UP" if loaded else "DEGRADED",
        "model_loaded": loaded,
    }


@app.get("/model-info")
def model_info() -> dict[str, Any]:
    bundle = get_bundle()
    return {
        "model_version": bundle["model_version"],
        "selected_model": bundle["selected_model_name"],
        "features": bundle["features"],
        "metrics": bundle["metrics"],
    }


@app.post("/predict-eta", response_model=EtaPredictionResponse)
def predict_eta(payload: EtaPredictionRequest) -> EtaPredictionResponse:
    bundle = get_bundle()
    feature_names: list[str] = bundle["features"]
    row = pd.DataFrame([{
        "distance_km": payload.distance_km,
        "store_prep_time_minutes": payload.store_prep_time_minutes,
        "partner_workload_ratio": payload.partner_workload_ratio,
        "active_deliveries_count": payload.active_deliveries_count,
        "hour_of_day": payload.hour_of_day,
        "day_of_week": payload.day_of_week,
        "partner_avg_delivery_minutes": payload.partner_avg_delivery_minutes,
        "prep_delay_minutes": payload.prep_delay_minutes,
    }])[feature_names]

    prediction = float(bundle["model"].predict(row)[0])
    bounded = round(max(4.0, prediction), 2)

    return EtaPredictionResponse(
        order_id=payload.order_id,
        predicted_duration_minutes=bounded,
        model_version=bundle["model_version"],
        selected_model=bundle["selected_model_name"],
        prediction_status="ML_SUCCESS",
    )
