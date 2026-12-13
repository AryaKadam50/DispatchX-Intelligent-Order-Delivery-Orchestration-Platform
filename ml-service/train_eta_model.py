"""Offline ETA regression dataset generator, trainer, and evaluator for DispatchX."""

from __future__ import annotations

import json
from pathlib import Path
import joblib
import matplotlib
matplotlib.use("Agg")
import matplotlib.pyplot as plt
import numpy as np
import pandas as pd
from sklearn.compose import ColumnTransformer
from sklearn.ensemble import RandomForestRegressor
from sklearn.linear_model import LinearRegression
from sklearn.metrics import mean_absolute_error, root_mean_squared_error, r2_score
from sklearn.model_selection import train_test_split
from sklearn.pipeline import Pipeline
from sklearn.preprocessing import StandardScaler

BASE_DIR = Path(__file__).resolve().parent
DATA_DIR = BASE_DIR / "data"
ARTIFACTS_DIR = BASE_DIR / "artifacts"

FEATURE_COLUMNS = [
    "distance_km",
    "store_prep_time_minutes",
    "partner_workload_ratio",
    "active_deliveries_count",
    "hour_of_day",
    "day_of_week",
    "partner_avg_delivery_minutes",
    "prep_delay_minutes",
]
TARGET_COLUMN = "actual_delivery_minutes"
RANDOM_SEED = 42
NUM_RECORDS = 10_000
MODEL_VERSION = "eta-rf-v1.0.0"


def generate_synthetic_dataset(num_records: int = NUM_RECORDS, seed: int = RANDOM_SEED) -> pd.DataFrame:
    """Generate realistic quick-commerce delivery records using only prediction-time features."""
    rng = np.random.default_rng(seed)

    distance_km = np.round(rng.uniform(0.35, 8.5, size=num_records), 3)
    store_prep_time = rng.integers(5, 21, size=num_records).astype(float)
    active_deliveries = rng.choice([0, 1, 2, 3, 4], size=num_records, p=[0.30, 0.32, 0.22, 0.12, 0.04])
    max_capacity = np.maximum(3, active_deliveries + rng.integers(0, 2, size=num_records))
    partner_workload_ratio = np.round(active_deliveries / max_capacity, 4)

    hour_probs = np.array([
        0.01, 0.01, 0.01, 0.01, 0.01, 0.01, 0.02, 0.04,
        0.06, 0.06, 0.05, 0.06, 0.08, 0.08, 0.05, 0.04,
        0.05, 0.06, 0.08, 0.09, 0.08, 0.05, 0.03, 0.02,
    ])
    hour_probs = hour_probs / hour_probs.sum()
    hour_of_day = rng.choice(np.arange(24), size=num_records, p=hour_probs)
    day_of_week = rng.integers(0, 7, size=num_records)

    partner_avg_delivery = np.round(rng.normal(loc=17.0, scale=2.8, size=num_records).clip(11.0, 28.0), 2)
    prep_delay = np.round(rng.exponential(scale=1.8, size=num_records).clip(0.0, 12.0), 2)

    # Peak traffic factor (lunch 12-14, evening 18-21, weekend evening)
    is_lunch_peak = ((hour_of_day >= 12) & (hour_of_day <= 14)).astype(float)
    is_evening_peak = ((hour_of_day >= 18) & (hour_of_day <= 21)).astype(float)
    is_weekend = (day_of_week >= 5).astype(float)

    traffic_multiplier = 1.0 + 0.18 * is_lunch_peak + 0.30 * is_evening_peak + 0.10 * is_weekend * is_evening_peak
    travel_minutes = distance_km * 3.15 * traffic_multiplier
    prep_component = 0.65 * store_prep_time + 0.90 * prep_delay
    workload_penalty = active_deliveries * 2.15 + (partner_workload_ratio ** 2) * 3.8
    partner_skill_adj = 0.28 * (partner_avg_delivery - 16.5)

    noise = rng.normal(loc=0.0, scale=1.35, size=num_records)
    actual_minutes = np.round(
        np.maximum(5.0, travel_minutes + prep_component + workload_penalty + partner_skill_adj + noise),
        2,
    )

    return pd.DataFrame({
        "distance_km": distance_km,
        "store_prep_time_minutes": store_prep_time,
        "partner_workload_ratio": partner_workload_ratio,
        "active_deliveries_count": active_deliveries,
        "hour_of_day": hour_of_day,
        "day_of_week": day_of_week,
        "partner_avg_delivery_minutes": partner_avg_delivery,
        "prep_delay_minutes": prep_delay,
        TARGET_COLUMN: actual_minutes,
    })


def evaluate_predictions(y_true: np.ndarray, y_pred: np.ndarray) -> dict[str, float]:
    return {
        "mae": round(float(mean_absolute_error(y_true, y_pred)), 4),
        "rmse": round(float(root_mean_squared_error(y_true, y_pred)), 4),
        "r2": round(float(r2_score(y_true, y_pred)), 4),
    }


def train_and_evaluate() -> dict:
    DATA_DIR.mkdir(parents=True, exist_ok=True)
    ARTIFACTS_DIR.mkdir(parents=True, exist_ok=True)

    df = generate_synthetic_dataset()
    csv_path = DATA_DIR / "eta_synthetic_10k.csv"
    df.to_csv(csv_path, index=False)

    X = df[FEATURE_COLUMNS]
    y = df[TARGET_COLUMN]

    X_train, X_test, y_train, y_test = train_test_split(
        X, y, test_size=0.20, random_state=RANDOM_SEED
    )

    # 1. Baseline: Linear Regression with standard scaling
    lr_pipeline = Pipeline([
        ("preprocessor", ColumnTransformer([("scaler", StandardScaler(), FEATURE_COLUMNS)])),
        ("regressor", LinearRegression()),
    ])
    lr_pipeline.fit(X_train, y_train)
    lr_preds = lr_pipeline.predict(X_test)
    lr_metrics = evaluate_predictions(y_test.to_numpy(), lr_preds)

    # 2. Primary: Random Forest Regressor (compact depth & estimator count for 8 GB RAM)
    rf_model = RandomForestRegressor(
        n_estimators=80,
        max_depth=12,
        min_samples_leaf=4,
        random_state=RANDOM_SEED,
        n_jobs=2,
    )
    rf_model.fit(X_train, y_train)
    rf_preds = rf_model.predict(X_test)
    rf_metrics = evaluate_predictions(y_test.to_numpy(), rf_preds)

    # Select best model by lowest test RMSE
    selected_name = "RandomForestRegressor" if rf_metrics["rmse"] <= lr_metrics["rmse"] else "LinearRegression"
    selected_model = rf_model if selected_name == "RandomForestRegressor" else lr_pipeline
    selected_preds = rf_preds if selected_name == "RandomForestRegressor" else lr_preds

    importances = {
        feat: round(float(imp), 4)
        for feat, imp in sorted(
            zip(FEATURE_COLUMNS, rf_model.feature_importances_),
            key=lambda x: x[1],
            reverse=True,
        )
    }

    # Save Actual vs Predicted visualization
    fig, ax = plt.subplots(figsize=(7, 5))
    sample_idx = np.linspace(0, len(y_test) - 1, min(300, len(y_test)), dtype=int)
    y_true_sample = y_test.to_numpy()[sample_idx]
    y_pred_sample = selected_preds[sample_idx]
    ax.scatter(y_true_sample, y_pred_sample, alpha=0.55, s=18, color="#f97316", label="Test Samples")
    lims = [min(y_true_sample.min(), y_pred_sample.min()), max(y_true_sample.max(), y_pred_sample.max())]
    ax.plot(lims, lims, "--", color="#0f172a", linewidth=1.5, label="Ideal y = x")
    ax.set_xlabel("Actual Delivery Duration (min)")
    ax.set_ylabel("Predicted Delivery Duration (min)")
    ax.set_title(f"DispatchX ETA: {selected_name} (MAE={rf_metrics['mae']:.2f}m, R²={rf_metrics['r2']:.3f})")
    ax.legend()
    ax.grid(alpha=0.25)
    fig.tight_layout()
    plot_path = ARTIFACTS_DIR / "actual_vs_predicted.png"
    fig.savefig(plot_path, dpi=140)
    plt.close(fig)

    report = {
        "model_version": MODEL_VERSION,
        "dataset_records": len(df),
        "train_records": len(X_train),
        "test_records": len(X_test),
        "random_seed": RANDOM_SEED,
        "features": FEATURE_COLUMNS,
        "baseline_linear_regression": lr_metrics,
        "random_forest": rf_metrics,
        "selected_model": selected_name,
        "feature_importance": importances,
    }

    bundle = {
        "model": selected_model,
        "model_version": MODEL_VERSION,
        "selected_model_name": selected_name,
        "features": FEATURE_COLUMNS,
        "metrics": report,
    }
    joblib.dump(bundle, ARTIFACTS_DIR / "eta_model.joblib", compress=3)

    with open(ARTIFACTS_DIR / "evaluation_metrics.json", "w", encoding="utf-8") as f:
        json.dump(report, f, indent=2)

    print(json.dumps(report, indent=2))
    return report


if __name__ == "__main__":
    train_and_evaluate()
