package com.dispatchx.ai.dto;

import com.dispatchx.ai.entity.AiMessage;
import com.dispatchx.ai.entity.AiMessage.SenderRole;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;

public record ChatMessageResponse(
        Long id,
        Long conversationId,
        SenderRole senderRole,
        String content,
        String responseMode,
        List<String> toolsInvoked,
        Instant createdAt
) {
    public static ChatMessageResponse from(AiMessage message) {
        List<String> tools = (message.getToolsInvoked() == null || message.getToolsInvoked().isBlank())
                ? List.of()
                : Arrays.stream(message.getToolsInvoked().split(","))
                        .map(String::trim)
                        .filter(s -> !s.isEmpty())
                        .toList();
        return new ChatMessageResponse(
                message.getId(),
                message.getConversation().getId(),
                message.getSenderRole(),
                message.getContent(),
                message.getResponseMode(),
                tools,
                message.getCreatedAt()
        );
    }
}
