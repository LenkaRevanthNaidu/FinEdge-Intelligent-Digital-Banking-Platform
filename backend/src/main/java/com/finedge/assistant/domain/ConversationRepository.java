package com.finedge.assistant.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ConversationRepository extends JpaRepository<Conversation, UUID> {

    /** The owner is part of the query, so someone else's conversation simply does not exist. */
    Optional<Conversation> findByIdAndUserId(UUID id, UUID userId);

    List<Conversation> findTop20ByUserIdOrderByUpdatedAtDesc(UUID userId);
}
