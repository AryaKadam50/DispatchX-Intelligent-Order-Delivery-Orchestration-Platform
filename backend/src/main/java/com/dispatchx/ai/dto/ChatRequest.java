package com.dispatchx.ai.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ChatRequest(
        Long conversationId,

        @NotBlank(message = "Message cannot be empty")
        @Size(max = 1200, message = "Message cannot exceed 1200 characters")
        String message
) {
}
