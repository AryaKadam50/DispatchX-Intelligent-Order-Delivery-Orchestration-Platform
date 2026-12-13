# DispatchX — AI Operations Assistant Architecture & Security Boundaries

```mermaid
flowchart TD
    ADM["Authenticated Admin (JWT ROLE_ADMIN)"] -->|"POST /api/v1/admin/ai/chat or /chat/stream"| SEC["SecurityConfig + @PreAuthorize('hasRole(ADMIN)')"]
    SEC --> CTRL["AdminAiAssistantController (Validates ChatRequest length <= 1200 chars)"]
    CTRL --> GUARD["PromptGuardService (Secondary heuristic block for SQL / Secret / Jailbreak prompts)"]
    GUARD --> OWN["AiAssistantService: Verify AiConversation.adminUserId == principal.getId() (403 on mismatch)"]

    OWN --> MODE{"AI_ASSISTANT_ENABLED=true & OPENAI_API_KEY configured?"}
    MODE -- "No (Default Dev / Offline)" --> DEMO["Deterministic Tool Router (DEMO_DETERMINISTIC)"]
    MODE -- "Yes (Timeout: 12000ms)" --> SPRINGAI["Spring AI ChatClient (External OpenAI API)"]

    DEMO --> TOOLS["OperationsAssistantTools (11 @Tool @Transactional(readOnly = true) methods)"]
    SPRINGAI -->|"Model selects safe tool calls (auto fallback to DEMO on API error/timeout)"| TOOLS

    TOOLS --> REPOS["Order / Delivery / Partner / Store / Payment / EtaPrediction Repositories (Parameterized JPA Only)"]
    REPOS --> PG[("PostgreSQL 17")]

    TOOLS --> SAVE["Persist USER & ASSISTANT Messages + tools_invoked + response_mode -> ai_messages"]
    SAVE --> OUT["JSON ChatMessageResponse OR SseEmitter ('chunk' + 'done' events)"]
```

## Defense-in-Depth Boundaries
1. **Transport & Auth:** Both `/chat` and `/chat/stream` require `ROLE_ADMIN`; `DispatcherType.ASYNC` permits only authenticated post-auth `SseEmitter` dispatch.
2. **Ownership:** Every conversation lookup, message append, or delete verifies `conversation.adminUserId.equals(principal.getId())`.
3. **Read-Only Data Access:** The LLM never receives raw SQL execution tools, filesystem paths, environment variables, or mutation services; every `@Tool` validates arguments (`orderId > 0`, regex-sanitized `zone`, strict `YYYY-MM-DD` date parsing) inside `@Transactional(readOnly = true)` Spring Data methods.
