# DispatchX — High-Level System Architecture

```mermaid
flowchart LR
    U["Web Browser (Customer / Admin / Partner)"] -->|HTTP / SPA / SSE| NGINX["Nginx 1.27 (frontend, port 80)"]

    NGINX -->|"Static Vite Assets + SPA fallback"| SPA["React 18 + Vite + Recharts SPA"]
    NGINX -->|"/api/** Reverse Proxy (buffering off)"| API["Spring Boot 3.4.5 Modular Monolith (port 8080)"]

    subgraph Monolith["backend/ — Modular Monolith (Java 21)"]
        AUTH["auth / user (JWT HS256 + BCrypt RBAC)"]
        CAT["store / product / inventory (SELECT FOR UPDATE + @Version)"]
        ORD["cart / order / payment / idempotency (SHA-256 key lock)"]
        DEL["delivery (Haversine + weighted partner scoring)"]
        ETA["eta (EtaPredictionClient + Rule-Based Fallback)"]
        AI["ai (Spring AI 1.0.0 + 11 read-only @Tool methods)"]
        OUT["outbox (Transactional Outbox + Relay + Idempotent Consumer)"]
        OBS["common.observability (Structured JSON + Micrometer)"]
    end

    API --- AUTH
    API --- CAT
    API --- ORD
    API --- DEL
    API --- ETA
    API --- AI
    API --- OUT
    API --- OBS

    ORD -->|"ACID Transactions + Flyway V1-V6"| PG[("PostgreSQL 17")]
    ETA -->|"POST /predict-eta (1.5s connect / 2.5s read)"| ML["FastAPI + Scikit-learn RandomForest (ml-service:8000)"]
    AI -->|"Optional External ChatClient (12s timeout)"| LLM["OpenAI API (or DEMO_DETERMINISTIC)"]

    CAT -.->|"Optional REDIS_ENABLED=true"| REDIS[("Redis 7 (Catalog Cache + Rate Limit)")]
    OUT -.->|"Optional KAFKA_ENABLED=true"| KAFKA[("Apache Kafka + DLT")]
    OBS -.->|"Optional observability profile (Scrape Token)"| PROM["Prometheus"] --> GRAF["Grafana (3 Dashboards)"]
```

## Key Architectural Properties
- **Modular Monolith First:** Domain boundaries live cleanly in separate Java packages (`auth`, `store`, `product`, `inventory`, `cart`, `order`, `payment`, `idempotency`, `delivery`, `eta`, `ai`, `outbox`, `analytics`, `cache`) backed by a single transactional PostgreSQL database, avoiding distributed network hops and two-phase commit overhead on an 8 GB RAM host.
- **Optional Infrastructure Toggles:** Redis (`REDIS_ENABLED=false`), Kafka (`KAFKA_ENABLED=false`), OpenAI (`AI_ASSISTANT_ENABLED=false`), and Prometheus/Grafana remain strictly opt-in; core checkout, delivery dispatch, ETA fallback, and tool-grounded AI queries work cleanly without them.
