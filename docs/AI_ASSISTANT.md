# DispatchX — AI Operations Assistant Architecture & Security

## 1. Purpose
DispatchX includes a **single read-only AI Operations Assistant** integrated into the Admin Control Tower to help operators diagnose live operational bottlenecks (overdue orders, slow stores, overloaded riders, failed payments, ETA accuracy) grounded strictly in PostgreSQL data.

---

## 2. Two Execution Modes (`GET /api/v1/admin/ai/status`)
1. **`DEMO_DETERMINISTIC` (Default when `AI_ASSISTANT_ENABLED=false` or no `OPENAI_API_KEY`):**
   - Requires zero paid API keys.
   - Routes admin questions deterministically to the appropriate read-only `@Tool` methods on `OperationsAssistantTools` and formats answers transparently from retrieved database facts.
   - Clearly badged in the React UI (`DEMO MODE`) and stored on every `ai_messages` row (`response_mode = 'DEMO_DETERMINISTIC'`).
2. **Live External LLM Mode (`AI_ASSISTANT_ENABLED=true` + `OPENAI_API_KEY`):**
   - Uses **Spring AI 1.0.0** `ChatClient` against OpenAI (`gpt-4o-mini` by default, configurable via `OPENAI_MODEL`, `OPENAI_MAX_TOKENS=700`, `AI_LLM_TIMEOUT_MS=12000`).
   - Registers all 11 read-only methods in `OperationsAssistantTools`.
   - If the external API times out or returns an error, `AiAssistantService` falls back gracefully to deterministic tool-grounded answering rather than crashing or hallucinating data.

---

## 3. Authorized Read-Only `@Tool` Surface (`OperationsAssistantTools`)
All methods execute under `@Transactional(readOnly = true)` against Spring Data JPA repositories:

1. `getOrderDetails(Long orderId)` — Order status, store info, item count, order age, payment status (`orderId > 0` checked)
2. `getDelayedOrders(String zone)` — Active orders >= 30 minutes old or past `estimatedArrivalAt`, filtered by regex-sanitized `zone`
3. `getOrderETA(Long orderId)` — Latest saved ETA prediction (`ML_SERVICE` vs `RULE_BASED_FALLBACK`), arrival timestamp, overdue flag, actual error if delivered
4. `getOverdueOrders()` — Active orders exceeding `estimatedArrivalAt`
5. `getDeliveryPartnerWorkload(String zone)` — Partner availability, active count, capacity utilization, overloaded count (`>= 66%` or `BUSY`)
6. `getAverageDeliveryTime(String zone)` — Observed actual completion average vs partner baseline average
7. `getOrderStatistics(String date)` — Order counts by status, succeeded revenue, failed payments for `'today'` or strict `YYYY-MM-DD`
8. `getDeliveryAssignmentDetails(Long orderId)` — Selected partner, Haversine distance, weighted score, assignment rationale
9. `getStorePreparationMetrics(String zone)` — Configured `avgPrepTimeMinutes` and active prep queue depth per dark store
10. `getETAPredictionAccuracy(String dateRange)` — Prediction counts (`ML_SERVICE` vs `RULE_BASED_FALLBACK`), completed comparisons, MAE, signed error
11. `getRecentFailedPayments()` — Latest 10 `FAILED` payment records & failure reasons

---

## 4. Security & Anti-Hallucination Controls
- **Endpoint RBAC:** `/api/v1/admin/**` requires `ROLE_ADMIN` in `SecurityConfig` and `@PreAuthorize("hasRole('ADMIN')")` across `GET /status`, `POST/GET/DELETE /conversations`, `POST /chat`, and `POST /chat/stream` (`DispatcherType.ASYNC` permitted only after filter authentication).
- **Conversation Ownership:** Every read, message send, or delete checks `conversation.getAdminUser().getId().equals(adminUserId)` (`UnauthorizedAccessException` / `403 Forbidden` across admins).
- **Tool Boundaries (Primary Security Layer):** No arbitrary SQL tool, no mutation endpoints (`cancel`, `updateStock`, `assign`), regex zone sanitization, strict positive numeric ID checks, bounded prompt length (`<= 1200` chars).
- **Prompt Guard (Secondary Defense-in-Depth):** `PromptGuardService` rejects prompt-injection strings attempting to extract secrets, run raw SQL, or override assistant role instructions.
- **Fact vs. Prediction Separation:** System prompts and tool outputs explicitly distinguish `predictedDurationMinutes` / `predictionSource` (`ML_SERVICE` vs `RULE_BASED_FALLBACK`) from measured `actualDurationMinutes`.
