package com.dispatchx.ai.controller;

import com.dispatchx.ai.dto.ChatMessageResponse;
import com.dispatchx.ai.dto.ChatRequest;
import com.dispatchx.ai.dto.ConversationResponse;
import com.dispatchx.ai.dto.ConversationResponse.AssistantStatusResponse;
import com.dispatchx.ai.dto.ConversationResponse.ConversationDetailResponse;
import com.dispatchx.ai.service.AiAssistantService;
import com.dispatchx.auth.security.UserPrincipal;
import com.dispatchx.common.dto.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

@RestController
@RequestMapping("/api/v1/admin/ai")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "AI Operations Assistant", description = "Admin-only Spring AI operational copilot with read-only tool calling")
public class AdminAiAssistantController {

    private static final Logger log = LoggerFactory.getLogger(AdminAiAssistantController.class);

    private final AiAssistantService assistantService;

    public AdminAiAssistantController(AiAssistantService assistantService) {
        this.assistantService = assistantService;
    }

    @GetMapping("/status")
    @Operation(summary = "Check AI assistant mode (SPRING_AI_LLM vs DEMO_DETERMINISTIC) and suggested questions")
    public ResponseEntity<ApiResponse<AssistantStatusResponse>> getStatus() {
        return ResponseEntity.ok(ApiResponse.ok(assistantService.getStatus()));
    }

    @PostMapping("/conversations")
    @Operation(summary = "Create a new AI assistant conversation")
    public ResponseEntity<ApiResponse<ConversationResponse>> createConversation(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(required = false) String title
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok(assistantService.createConversation(principal.getId(), title)));
    }

    @GetMapping("/conversations")
    @Operation(summary = "List admin's AI assistant conversations")
    public ResponseEntity<ApiResponse<List<ConversationResponse>>> listConversations(
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        return ResponseEntity.ok(ApiResponse.ok(assistantService.listConversations(principal.getId())));
    }

    @GetMapping("/conversations/{conversationId}")
    @Operation(summary = "Fetch messages in an owned AI assistant conversation")
    public ResponseEntity<ApiResponse<ConversationDetailResponse>> getConversation(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable Long conversationId
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                assistantService.getConversation(principal.getId(), conversationId)));
    }

    @DeleteMapping("/conversations/{conversationId}")
    @Operation(summary = "Delete an owned AI assistant conversation")
    public ResponseEntity<ApiResponse<Void>> deleteConversation(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable Long conversationId
    ) {
        assistantService.deleteConversation(principal.getId(), conversationId);
        return ResponseEntity.ok(ApiResponse.ok("Conversation deleted", null));
    }

    @PostMapping("/chat")
    @Operation(summary = "Send a message to the AI Operations Assistant")
    public ResponseEntity<ApiResponse<ChatMessageResponse>> chat(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody ChatRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.ok(assistantService.chat(principal.getId(), request)));
    }

    @PostMapping(value = "/chat/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @Operation(summary = "Send a message and stream the AI Operations Assistant response via SSE")
    public SseEmitter streamChat(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody ChatRequest request
    ) {
        SseEmitter emitter = new SseEmitter(30_000L);
        AtomicBoolean disconnected = new AtomicBoolean(false);
        emitter.onCompletion(() -> disconnected.set(true));
        emitter.onTimeout(() -> {
            disconnected.set(true);
            emitter.complete();
        });
        emitter.onError(err -> disconnected.set(true));

        ChatMessageResponse response = assistantService.chat(principal.getId(), request);
        try {
            if (disconnected.get()) {
                return emitter;
            }
            emitter.send(SseEmitter.event().name("meta").data(Map.of(
                    "conversationId", response.conversationId(),
                    "responseMode", response.responseMode(),
                    "toolsInvoked", response.toolsInvoked()
            )));
            String[] words = response.content().split("(?<=\\s)");
            StringBuilder batch = new StringBuilder();
            for (int i = 0; i < words.length; i++) {
                if (disconnected.get()) {
                    return emitter;
                }
                batch.append(words[i]);
                if (i % 4 == 3 || i == words.length - 1) {
                    emitter.send(SseEmitter.event().name("chunk").data(batch.toString()));
                    batch.setLength(0);
                }
            }
            if (!disconnected.get()) {
                emitter.send(SseEmitter.event().name("done").data(response));
                emitter.complete();
            }
        } catch (IOException ex) {
            log.debug("SSE client disconnected mid-stream: {}", ex.getMessage());
            disconnected.set(true);
        } catch (RuntimeException ex) {
            if (!disconnected.get()) {
                emitter.completeWithError(ex);
            }
        }
        return emitter;
    }
}
