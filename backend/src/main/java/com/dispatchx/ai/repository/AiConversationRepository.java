package com.dispatchx.ai.repository;

import com.dispatchx.ai.entity.AiConversation;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AiConversationRepository extends JpaRepository<AiConversation, Long> {
    List<AiConversation> findByAdminUserIdOrderByUpdatedAtDesc(Long adminUserId);
}
