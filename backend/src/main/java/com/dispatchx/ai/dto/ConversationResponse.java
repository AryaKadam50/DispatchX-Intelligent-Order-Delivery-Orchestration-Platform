package com.dispatchx.ai.dto;

import com.dispatchx.ai.entity.AiConversation;

import java.time.Instant;
import java.util.List;

public record ConversationResponse(
        Long id,
        String title,
        Instant createdAt,
        Instant updatedAt
) {
    public static ConversationResponse from(AiConversation c) {
        return new ConversationResponse(c.getId(), c.getTitle(), c.getCreatedAt(), c.getUpdatedAt());
    }

    public record ConversationDetailResponse(
            Long id,
            String title,
            Instant createdAt,
            Instant updatedAt,
            List<ChatMessageResponse> messages
    ) {
    }

    public record AssistantStatusResponse(
            boolean llmConfigured,
            String activeMode,
            String modelName,
            List<String> suggestedQuestions
    ) {
    }
}
