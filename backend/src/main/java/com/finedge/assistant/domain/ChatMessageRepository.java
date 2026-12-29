package com.finedge.assistant.domain;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ChatMessageRepository extends JpaRepository<ChatMessage, UUID> {

    List<ChatMessage> findByConversationIdOrderByCreatedAt(UUID conversationId);

    List<ChatMessage> findTop3ByConversationIdOrderByCreatedAtDesc(UUID conversationId);
}
