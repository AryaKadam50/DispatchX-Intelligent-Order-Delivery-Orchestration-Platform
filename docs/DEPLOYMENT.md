# DispatchX Deployment Guide (Local Dev, Docker Compose & Kind Kubernetes)

## 1. Resource Budget & Design Philosophy
Designed for an **8 GB RAM Apple Silicon MacBook Air**:
- Default mode requires only **PostgreSQL 17** (plus optional Python FastAPI for ML ETA; falls back automatically when stopped).
- Kafka, Redis, Prometheus, Grafana, and Kubernetes stay strictly optional behind Compose profiles and `k8s/` manifests.

---

## 2. Mode A: Lightweight Local Development
```bash
# 1. Start PostgreSQL 17
cp .env.example .env
docker compose up -d postgres

# 2. (Optional) Start FastAPI ETA Inference Service
PYTHONPATH=ml-service ml-service/.venv/bin/uvicorn app:app --host 127.0.0.1 --port 8000

# 3. Start Spring Boot Backend & React Frontend
JAVA_HOME=/opt/homebrew/opt/openjdk@21 mvn -f backend/pom.xml spring-boot:run
npm --prefix frontend run dev
```

---

## 3. Mode B: Production-Style Docker Compose
- **Backend (`backend/Dockerfile`):** Multi-stage Maven (`maven:3.9.9-eclipse-temurin-21-alpine` -> `eclipse-temurin:21-jre-alpine`), non-root UID `1001`, `MaxRAMPercentage=75.0`, `/actuator/health` probe. Built size: `171 MB` content (`493 MB` disk).
- **Frontend (`frontend/Dockerfile` + `frontend/nginx.conf`):** Multi-stage Node 20 -> Nginx `1.27-alpine`, serves static assets, SPA fallback (`try_files $uri $uri/ /index.html`), `/api/` reverse proxy to `http://backend:8080` (`proxy_buffering off` for SSE), `/healthz`. Built size: `22 MB` content (`76.9 MB` disk).
- **ML Service (`ml-service/Dockerfile`):** `python:3.12-slim` + runtime inference deps only (`requirements-runtime.txt`), non-root UID `1001`, bundles `eta_model.joblib`, `/health` probe. Built size: `155 MB` content (`721 MB` disk).

```bash
docker compose --env-file .env up -d --build --wait
# Optional profiles (enable individually as needed):
# docker compose --profile monitoring up -d   # Prometheus + Grafana
# docker compose --profile redis up -d        # Redis 7
# docker compose --profile kafka up -d        # Apache Kafka
docker compose down -v
```

---

## 4. Mode C: Local Kubernetes (Kind)
Verified on Kind `v0.33.0` / Kubernetes `v1.37.0`:
```bash
# 1. Create single-node cluster exposing NodePort 30080 -> localhost:30080
kind create cluster --config k8s/07-kind-cluster.yaml

# 2. Build & load tagged images (never latest-only in CD)
docker compose --env-file .env.example build
docker tag dispatchx-backend:local dispatchx-backend:v1
docker tag dispatchx-frontend:local dispatchx-frontend:v1
docker tag dispatchx-ml-service:local dispatchx-ml-service:v1
kind load docker-image dispatchx-backend:v1 dispatchx-frontend:v1 dispatchx-ml-service:v1 --name dispatchx

# 3. Create namespace & secrets locally (k8s/02-secrets.yaml is gitignored)
kubectl apply -f k8s/00-namespace.yaml
kubectl -n dispatchx create secret generic dispatchx-secrets \
  --from-literal=DB_USERNAME=dispatchx \
  --from-literal=DB_PASSWORD='your-strong-db-password' \
  --from-literal=JWT_SECRET='your-32-plus-char-random-jwt-signing-secret' \
  --from-literal=OPENAI_API_KEY='not-configured'

# 4. Deploy manifests
kubectl apply -f k8s/01-configmap.yaml -f k8s/03-postgres.yaml -f k8s/04-ml-service.yaml -f k8s/05-backend.yaml -f k8s/06-frontend.yaml
kubectl -n dispatchx get pods,svc,pvc

# 5. Scale, Rolling Update & Rollback
kubectl -n dispatchx scale deployment/backend --replicas=2
kubectl -n dispatchx set image deployment/backend backend=dispatchx-backend:v2
kubectl -n dispatchx rollout status deployment/backend
kubectl -n dispatchx rollout undo deployment/backend

# 6. Teardown
kind delete cluster --name dispatchx
```

### Kubernetes Hardening Highlights
- `k8s/03-postgres.yaml` sets `PGDATA=/var/lib/postgresql/data/pgdata` so PostgreSQL `initdb` ignores the root PVC `lost+found` directory.
- `k8s/05-backend.yaml` pairs `RollingUpdate` (`maxUnavailable: 0`, `maxSurge: 1`) with `startupProbe`/`readinessProbe`/`livenessProbe` on `/actuator/health` and `lifecycle.preStop: sleep 5` so `kube-proxy` drains endpoints cleanly prior to Tomcat shutdown.

---

## 5. GitHub Actions CI/CD & GHCR
- **CI (`.github/workflows/ci.yml`):** Runs on `pull_request` and `push` (`main`, `develop`, `phase-*`) -> Maven tests (`39`), Python `pytest` (`9`), React Vite production build, Compose validation (`config -q`), Docker image builds (`push: false`), K8s YAML syntax validation.
- **CD (`.github/workflows/cd.yml`):** Triggered manually (`workflow_dispatch`) or on `v*.*.*` tags -> enforces mandatory `test-gate` job (`needs: [test-gate]`), blocking image publication if any test fails. Publishes tagged images (`sha-<shortsha>` + release version) to `ghcr.io/<owner>/dispatchx-{backend,frontend,ml-service}` and prints manual `kubectl set image` rollout commands.
