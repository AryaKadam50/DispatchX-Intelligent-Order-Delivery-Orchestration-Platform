# syntax=docker/dockerfile:1.7
FROM python:3.12-slim
WORKDIR /app

ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1

COPY requirements-runtime.txt .
RUN pip install --no-cache-dir -r requirements-runtime.txt

RUN addgroup --system --gid 1001 dispatchx && adduser --system --uid 1001 --ingroup dispatchx dispatchx

COPY --chown=1001:1001 app.py ./
COPY --chown=1001:1001 artifacts/eta_model.joblib artifacts/evaluation_metrics.json ./artifacts/

USER 1001

EXPOSE 8000

HEALTHCHECK --interval=15s --timeout=3s --start-period=10s --retries=3 \
    CMD ["python", "-c", "import urllib.request; urllib.request.urlopen('http://127.0.0.1:8000/health', timeout=3)"]

CMD ["uvicorn", "app:app", "--host", "0.0.0.0", "--port", "8000"]
