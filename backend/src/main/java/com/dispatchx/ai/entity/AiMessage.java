package com.dispatchx.ai.entity;

import jakarta.persistence.*;

import java.time.Instant;

@Entity
@Table(name = "ai_messages")
public class AiMessage {

    public enum SenderRole {
        USER,
        ASSISTANT,
        SYSTEM
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "conversation_id", nullable = false)
    private AiConversation conversation;

    @Enumerated(EnumType.STRING)
    @Column(name = "sender_role", nullable = false, length = 20)
    private SenderRole senderRole;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String content;

    @Column(name = "response_mode", length = 30)
    private String responseMode;

    @Column(name = "tools_invoked", length = 500)
    private String toolsInvoked;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    protected AiMessage() {
    }

    public AiMessage(
            AiConversation conversation,
            SenderRole senderRole,
            String content,
            String responseMode,
            String toolsInvoked
    ) {
        this.conversation = conversation;
        this.senderRole = senderRole;
        this.content = content;
        this.responseMode = responseMode;
        this.toolsInvoked = toolsInvoked;
        this.createdAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public AiConversation getConversation() {
        return conversation;
    }

    public SenderRole getSenderRole() {
        return senderRole;
    }

    public String getContent() {
        return content;
    }

    public String getResponseMode() {
        return responseMode;
    }

    public String getToolsInvoked() {
        return toolsInvoked;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
