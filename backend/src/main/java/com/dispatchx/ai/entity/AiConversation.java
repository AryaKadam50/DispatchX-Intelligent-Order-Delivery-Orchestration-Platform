package com.dispatchx.ai.entity;

import com.dispatchx.common.entity.AuditedEntity;
import jakarta.persistence.*;

@Entity
@Table(name = "ai_conversations")
public class AiConversation extends AuditedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "admin_user_id", nullable = false)
    private Long adminUserId;

    @Column(nullable = false, length = 160)
    private String title;

    protected AiConversation() {
    }

    public AiConversation(Long adminUserId, String title) {
        this.adminUserId = adminUserId;
        this.title = title;
    }

    public Long getId() {
        return id;
    }

    public Long getAdminUserId() {
        return adminUserId;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }
}
