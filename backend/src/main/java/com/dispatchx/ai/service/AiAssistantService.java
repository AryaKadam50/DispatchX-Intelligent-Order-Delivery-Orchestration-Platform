package com.dispatchx.ai.service;

import com.dispatchx.ai.dto.ChatMessageResponse;
import com.dispatchx.ai.dto.ChatRequest;
import com.dispatchx.ai.dto.ConversationResponse;
import com.dispatchx.ai.dto.ConversationResponse.AssistantStatusResponse;
import com.dispatchx.ai.dto.ConversationResponse.ConversationDetailResponse;
import com.dispatchx.ai.entity.AiConversation;
import com.dispatchx.ai.entity.AiMessage;
import com.dispatchx.ai.entity.AiMessage.SenderRole;
import com.dispatchx.ai.repository.AiConversationRepository;
import com.dispatchx.ai.repository.AiMessageRepository;
import com.dispatchx.ai.tools.OperationsAssistantTools;
import com.dispatchx.common.exception.ResourceNotFoundException;
import com.dispatchx.common.exception.UnauthorizedAccessException;
import com.dispatchx.common.observability.DispatchXMetrics;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.concurrent.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class AiAssistantService {

    private static final Logger log = LoggerFactory.getLogger(AiAssistantService.class);
    private static final Pattern ORDER_ID_PATTERN = Pattern.compile("(?i)(?:order\\s*#?|#)(\\d+)");
    private static final List<String> KNOWN_ZONES = List.of("Bandra", "Lower Parel", "Powai", "Juhu", "Worli");

    private static final String SYSTEM_PROMPT = """
            You are DispatchX Operations Copilot for platform administrators.
            STRICT RULES:
            1. Retrieve ALL operational facts exclusively through the provided read-only tools.
            2. Never invent order IDs, statuses, ETA predictions, partner metrics, or statistics.
            3. Always distinguish observed factual metrics (order status, actual duration, partner workload)
               from predicted values (ML_SERVICE vs RULE_BASED_FALLBACK ETA predictions).
            4. If data is missing or an order does not exist, state that clearly.
            5. You are strictly read-only. Never claim to modify orders, inventory, or execute SQL.
            """;

    private static final List<String> SUGGESTED_QUESTIONS = List.of(
            "Summarize today's delivery performance.",
            "Show me orders pending for more than 30 minutes.",
            "Which delivery partners are overloaded?",
            "Which stores have the longest preparation times?",
            "Show recent failed payments.",
            "What is the ETA prediction accuracy?"
    );

    private record LlmCallResult(String content, List<String> invokedTools) {
    }

    private final AiConversationRepository conversationRepository;
    private final AiMessageRepository messageRepository;
    private final OperationsAssistantTools tools;
    private final PromptGuardService promptGuard;
    private final ObjectProvider<ChatClient.Builder> chatClientBuilderProvider;
    private final boolean aiEnabled;
    private final String openAiApiKey;
    private final String modelName;
    private final long llmTimeoutMs;
    private final DispatchXMetrics metrics;
    private final ExecutorService llmExecutor = Executors.newCachedThreadPool();

    public AiAssistantService(
            AiConversationRepository conversationRepository,
            AiMessageRepository messageRepository,
            OperationsAssistantTools tools,
            PromptGuardService promptGuard,
            ObjectProvider<ChatClient.Builder> chatClientBuilderProvider,
            boolean aiEnabled,
            String openAiApiKey,
            String modelName,
            long llmTimeoutMs
    ) {
        this(conversationRepository, messageRepository, tools, promptGuard, chatClientBuilderProvider,
                aiEnabled, openAiApiKey, modelName, llmTimeoutMs, DispatchXMetrics.noop());
    }

    @Autowired
    public AiAssistantService(
            AiConversationRepository conversationRepository,
            AiMessageRepository messageRepository,
            OperationsAssistantTools tools,
            PromptGuardService promptGuard,
            ObjectProvider<ChatClient.Builder> chatClientBuilderProvider,
            @Value("${dispatchx.ai.enabled:false}") boolean aiEnabled,
            @Value("${spring.ai.openai.api-key:not-configured}") String openAiApiKey,
            @Value("${spring.ai.openai.chat.options.model:gpt-4o-mini}") String modelName,
            @Value("${dispatchx.ai.llm-timeout-ms:12000}") long llmTimeoutMs,
            DispatchXMetrics metrics
    ) {
        this.conversationRepository = conversationRepository;
        this.messageRepository = messageRepository;
        this.tools = tools;
        this.promptGuard = promptGuard;
        this.chatClientBuilderProvider = chatClientBuilderProvider;
        this.aiEnabled = aiEnabled;
        this.openAiApiKey = openAiApiKey;
        this.modelName = modelName;
        this.llmTimeoutMs = llmTimeoutMs;
        this.metrics = metrics;
    }

    public AssistantStatusResponse getStatus() {
        boolean configured = isLlmConfigured();
        return new AssistantStatusResponse(
                configured,
                configured ? "SPRING_AI_LLM" : "DEMO_DETERMINISTIC",
                configured ? modelName : "deterministic-tool-router",
                SUGGESTED_QUESTIONS
        );
    }

    @Transactional
    public ConversationResponse createConversation(Long adminUserId, String title) {
        String safeTitle = (title == null || title.isBlank()) ? "Operations Session" : truncate(title.trim(), 150);
        AiConversation conv = conversationRepository.save(new AiConversation(adminUserId, safeTitle));
        return ConversationResponse.from(conv);
    }

    @Transactional(readOnly = true)
    public List<ConversationResponse> listConversations(Long adminUserId) {
        return conversationRepository.findByAdminUserIdOrderByUpdatedAtDesc(adminUserId).stream()
                .map(ConversationResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public ConversationDetailResponse getConversation(Long adminUserId, Long conversationId) {
        AiConversation conv = loadOwnedConversation(adminUserId, conversationId);
        List<ChatMessageResponse> messages = messageRepository
                .findByConversationIdOrderByCreatedAtAscIdAsc(conv.getId())
                .stream()
                .map(ChatMessageResponse::from)
                .toList();
        return new ConversationDetailResponse(
                conv.getId(), conv.getTitle(), conv.getCreatedAt(), conv.getUpdatedAt(), messages);
    }

    @Transactional
    public void deleteConversation(Long adminUserId, Long conversationId) {
        AiConversation conv = loadOwnedConversation(adminUserId, conversationId);
        conversationRepository.delete(conv);
    }

    @Transactional
    public ChatMessageResponse chat(Long adminUserId, ChatRequest request) {
        AiConversation conv = request.conversationId() != null
                ? loadOwnedConversation(adminUserId, request.conversationId())
                : conversationRepository.save(new AiConversation(adminUserId, truncate(request.message().trim(), 80)));

        String userText = request.message().trim();
        messageRepository.save(new AiMessage(conv, SenderRole.USER, userText, null, null));

        Optional<String> blockedReason = promptGuard.validateUserPrompt(userText);
        if (blockedReason.isPresent()) {
            log.warn("Blocked unsafe prompt from adminUserId={}", adminUserId);
            metrics.recordAiRequest("GUARDRAIL_BLOCKED");
            AiMessage blockedMsg = messageRepository.save(new AiMessage(
                    conv, SenderRole.ASSISTANT, blockedReason.get(), "GUARDRAIL_BLOCKED", ""));
            return ChatMessageResponse.from(blockedMsg);
        }

        String assistantReply;
        String responseMode;
        List<String> invokedTools;

        if (isLlmConfigured()) {
            try {
                LlmCallResult llmResult = invokeSpringAiLlmWithTimeout(conv.getId(), userText);
                assistantReply = llmResult.content();
                responseMode = "SPRING_AI_LLM";
                invokedTools = llmResult.invokedTools();
            } catch (Exception ex) {
                log.warn("Spring AI LLM invocation failed ({}); falling back to deterministic tool summary",
                        ex.getMessage());
                tools.beginTracking();
                try {
                    assistantReply = "[Fallback — External LLM API unavailable: " + ex.getMessage() + "]\n\n"
                            + runDeterministicToolCopilot(userText);
                    responseMode = "FALLBACK_DEMO_AFTER_LLM_ERROR";
                    invokedTools = tools.finishTracking();
                } finally {
                    tools.finishTracking();
                }
            }
        } else {
            tools.beginTracking();
            try {
                assistantReply = runDeterministicToolCopilot(userText);
                responseMode = "DEMO_DETERMINISTIC";
                invokedTools = tools.finishTracking();
            } finally {
                tools.finishTracking();
            }
        }

        metrics.recordAiRequest(responseMode);
        AiMessage savedReply = messageRepository.save(new AiMessage(
                conv,
                SenderRole.ASSISTANT,
                assistantReply,
                responseMode,
                String.join(",", invokedTools)
        ));
        return ChatMessageResponse.from(savedReply);
    }

    public boolean isLlmConfigured() {
        return aiEnabled
                && chatClientBuilderProvider.getIfAvailable() != null
                && openAiApiKey != null
                && !openAiApiKey.isBlank()
                && !openAiApiKey.contains("not-configured")
                && !openAiApiKey.equals("test-not-configured")
                && !openAiApiKey.equals("your-openai-api-key-here");
    }

    private LlmCallResult invokeSpringAiLlmWithTimeout(Long conversationId, String userText) throws Exception {
        ChatClient.Builder builder = chatClientBuilderProvider.getIfAvailable();
        if (builder == null) {
            throw new IllegalStateException("ChatClient.Builder bean is unavailable");
        }

        List<AiMessage> history = messageRepository.findByConversationIdOrderByCreatedAtAscIdAsc(conversationId);
        int start = Math.max(0, history.size() - 9);
        List<Message> contextMessages = new ArrayList<>();
        for (int i = start; i < history.size() - 1; i++) {
            AiMessage m = history.get(i);
            if (m.getSenderRole() == SenderRole.USER) {
                contextMessages.add(new UserMessage(m.getContent()));
            } else if (m.getSenderRole() == SenderRole.ASSISTANT) {
                contextMessages.add(new AssistantMessage(m.getContent()));
            }
        }

        Map<String, String> callerMdc = MDC.getCopyOfContextMap();
        CompletableFuture<LlmCallResult> future = CompletableFuture.supplyAsync(() -> {
            if (callerMdc != null) {
                MDC.setContextMap(callerMdc);
            }
            tools.beginTracking();
            try {
                ChatClient client = builder.build();
                String content = client.prompt()
                        .system(SYSTEM_PROMPT)
                        .messages(contextMessages)
                        .user(userText)
                        .tools(tools)
                        .call()
                        .content();
                if (content == null || content.isBlank()) {
                    throw new IllegalStateException("Empty response from LLM provider");
                }
                return new LlmCallResult(content, tools.finishTracking());
            } finally {
                tools.finishTracking();
                MDC.clear();
            }
        }, llmExecutor);

        try {
            return future.get(llmTimeoutMs, TimeUnit.MILLISECONDS);
        } catch (TimeoutException ex) {
            future.cancel(true);
            throw new IllegalStateException("LLM request timed out after " + llmTimeoutMs + "ms", ex);
        } catch (ExecutionException ex) {
            Throwable cause = ex.getCause();
            if (cause instanceof Exception e) {
                throw e;
            }
            throw new IllegalStateException("LLM execution failed", cause);
        }
    }

    private String runDeterministicToolCopilot(String prompt) {
        String lower = prompt.toLowerCase(Locale.ROOT);
        Long orderId = extractOrderId(prompt);
        String zone = extractZone(prompt);
        StringBuilder sb = new StringBuilder();

        if (orderId != null) {
            Map<String, Object> details = tools.getOrderDetails(orderId);
            if (Boolean.FALSE.equals(details.get("found"))) {
                return formatDemoFooter("Order #" + orderId + " was not found in DispatchX.");
            }
            Map<String, Object> eta = tools.getOrderETA(orderId);
            Map<String, Object> assignment = tools.getDeliveryAssignmentDetails(orderId);

            sb.append("Order ").append(details.get("orderNumber")).append(" (ID #").append(orderId).append("):\n");
            sb.append("• Factual Status: ").append(details.get("status"))
                    .append(" | Store: ").append(details.get("storeName"))
                    .append(" (avg prep ").append(details.get("storeAvgPrepMinutes")).append(" min)")
                    .append(" | Age: ").append(details.get("ageMinutes")).append(" min")
                    .append(" | Payment: ").append(details.get("paymentStatus")).append("\n");

            if (Boolean.TRUE.equals(eta.get("etaAvailable"))) {
                sb.append("• ETA Prediction (").append(eta.get("predictionSource")).append(", model ")
                        .append(eta.get("modelVersion")).append("): ")
                        .append(eta.get("predictedDurationMinutes")).append(" min, estimated arrival ")
                        .append(eta.get("estimatedArrivalAt"))
                        .append(" | Overdue: ").append(eta.get("overdue")).append("\n");
                if (eta.get("actualDurationMinutes") != null) {
                    sb.append("• Actual Measured Duration: ").append(eta.get("actualDurationMinutes"))
                            .append(" min (Abs Error: ").append(eta.get("absoluteErrorMinutes")).append(" min)\n");
                }
            } else {
                sb.append("• ETA Prediction: Not yet generated (delivery partner not assigned).\n");
            }

            if (Boolean.TRUE.equals(assignment.get("found"))) {
                sb.append("• Delivery Assignment: ").append(assignment.get("partnerName"))
                        .append(" (").append(assignment.get("deliveryStatus")).append(", ")
                        .append(assignment.get("distanceKm")).append(" km, score ")
                        .append(assignment.get("assignmentScore")).append(") — ")
                        .append(assignment.get("selectionExplanation")).append("\n");
            }
            return formatDemoFooter(sb.toString().trim());
        }

        if (lower.contains("overdue") || lower.contains("exceeded")) {
            Map<String, Object> overdue = tools.getOverdueOrders();
            sb.append("Overdue Active Orders (exceeded predicted ETA): ").append(overdue.get("overdueCount")).append("\n");
            sb.append("• Details: ").append(overdue.get("orders"));
            return formatDemoFooter(sb.toString());
        }

        if (lower.contains("delay") || lower.contains("pending") || lower.contains("30 min")) {
            Map<String, Object> delayed = tools.getDelayedOrders(zone);
            Map<String, Object> workload = tools.getDeliveryPartnerWorkload(zone);
            Map<String, Object> prep = tools.getStorePreparationMetrics(zone);
            sb.append("Delay & Bottleneck Analysis (Zone: ").append(zone.isEmpty() ? "ALL" : zone).append("):\n");
            sb.append("• Delayed Orders (>=30m pending or overdue ETA): ").append(delayed.get("delayedOrderCount"))
                    .append(" -> ").append(delayed.get("orders")).append("\n");
            sb.append("• Delivery Partner Workload: ").append(workload.get("overloadedPartners"))
                    .append(" overloaded out of ").append(workload.get("totalPartners")).append(" partner(s).\n");
            sb.append("• Store Prep Metrics: ").append(prep.get("stores"));
            return formatDemoFooter(sb.toString());
        }

        if (lower.contains("overload") || lower.contains("partner") || lower.contains("rider") || lower.contains("workload")) {
            Map<String, Object> workload = tools.getDeliveryPartnerWorkload(zone);
            sb.append("Delivery Partner Workload (Zone: ").append(zone.isEmpty() ? "ALL" : zone).append("):\n");
            sb.append("• Total Partners: ").append(workload.get("totalPartners"))
                    .append(" | Overloaded: ").append(workload.get("overloadedPartners")).append("\n");
            sb.append("• Breakdown: ").append(workload.get("partners"));
            return formatDemoFooter(sb.toString());
        }

        if (lower.contains("prep") || lower.contains("store")) {
            Map<String, Object> prep = tools.getStorePreparationMetrics(zone);
            sb.append("Store Preparation Metrics (Zone: ").append(zone.isEmpty() ? "ALL" : zone).append("):\n");
            sb.append("• Stores (sorted slowest prep first): ").append(prep.get("stores"));
            return formatDemoFooter(sb.toString());
        }

        if (lower.contains("failed payment") || lower.contains("payment")) {
            Map<String, Object> failed = tools.getRecentFailedPayments();
            sb.append("Recent Failed Payments (").append(failed.get("failedPaymentsCount")).append("):\n");
            sb.append("• Records: ").append(failed.get("recentFailedPayments"));
            return formatDemoFooter(sb.toString());
        }

        if (lower.contains("accuracy") || lower.contains("mae") || lower.contains("prediction")) {
            Map<String, Object> acc = tools.getETAPredictionAccuracy("all");
            sb.append("ETA Prediction Accuracy Analytics:\n");
            sb.append("• Total Predictions: ").append(acc.get("totalPredictions"))
                    .append(" (ML: ").append(acc.get("mlPredictionsCount"))
                    .append(", Fallback: ").append(acc.get("fallbackPredictionsCount")).append(")\n");
            sb.append("• Completed Deliveries Compared: ").append(acc.get("completedComparisons"))
                    .append(" | MAE: ").append(acc.get("meanAbsoluteErrorMinutes")).append(" min")
                    .append(" | Avg Signed Error: ").append(acc.get("averageSignedErrorMinutes")).append(" min");
            return formatDemoFooter(sb.toString());
        }

        if (lower.contains("average delivery") || lower.contains("avg delivery")) {
            Map<String, Object> avg = tools.getAverageDeliveryTime(zone);
            sb.append("Average Delivery Time (Zone: ").append(zone.isEmpty() ? "ALL" : zone).append("):\n");
            sb.append("• Actual Measured Avg: ").append(avg.get("actualAverageDeliveryMinutes"))
                    .append(" min (sample size: ").append(avg.get("completedDeliveriesSampleSize")).append(")\n");
            sb.append("• Partner Baseline Historical Avg: ").append(avg.get("partnerBaselineAverageMinutes")).append(" min");
            return formatDemoFooter(sb.toString());
        }

        Map<String, Object> stats = tools.getOrderStatistics("today");
        Map<String, Object> avg = tools.getAverageDeliveryTime(zone);
        Map<String, Object> acc = tools.getETAPredictionAccuracy("all");
        sb.append("Today's Operational Summary (UTC ").append(stats.get("dateUtc")).append("):\n");
        sb.append("• Orders: ").append(stats.get("totalOrders"))
                .append(" | Status Breakdown: ").append(stats.get("statusBreakdown")).append("\n");
        sb.append("• Succeeded Revenue: ₹").append(stats.get("succeededRevenue"))
                .append(" | Failed Payments: ").append(stats.get("failedPaymentsCount")).append("\n");
        sb.append("• Actual Avg Delivery Time: ").append(avg.get("actualAverageDeliveryMinutes"))
                .append(" min | ETA MAE: ").append(acc.get("meanAbsoluteErrorMinutes")).append(" min");
        return formatDemoFooter(sb.toString());
    }

    private String formatDemoFooter(String body) {
        return body + "\n\n[Demo Mode — Retrieved live PostgreSQL data via authorized read-only tools; configure OPENAI_API_KEY & AI_ASSISTANT_ENABLED=true for full LLM reasoning.]";
    }

    private Long extractOrderId(String prompt) {
        Matcher m = ORDER_ID_PATTERN.matcher(prompt);
        if (m.find()) {
            try {
                return Long.parseLong(m.group(1));
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    private String extractZone(String prompt) {
        String lower = prompt.toLowerCase(Locale.ROOT);
        for (String z : KNOWN_ZONES) {
            if (lower.contains(z.toLowerCase(Locale.ROOT))) {
                return z;
            }
        }
        return "";
    }

    private AiConversation loadOwnedConversation(Long adminUserId, Long conversationId) {
        AiConversation conv = conversationRepository.findById(conversationId)
                .orElseThrow(() -> new ResourceNotFoundException("Conversation not found: " + conversationId));
        if (!conv.getAdminUserId().equals(adminUserId)) {
            throw new UnauthorizedAccessException("You do not have access to this conversation");
        }
        return conv;
    }

    private String truncate(String text, int maxLen) {
        return text.length() <= maxLen ? text : text.substring(0, maxLen);
    }
}
