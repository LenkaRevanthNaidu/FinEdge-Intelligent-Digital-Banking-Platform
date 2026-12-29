package com.finedge.assistant.service;

import com.finedge.assistant.domain.ChatMessage;
import com.finedge.assistant.domain.ChatMessageRepository;
import com.finedge.assistant.domain.Conversation;
import com.finedge.assistant.domain.ConversationRepository;
import com.finedge.assistant.service.AnswerWriter.Answer;
import com.finedge.common.error.ApiException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Saved conversations. Every method takes the user's id, so nobody reaches another customer's chat. */
@Service
public class ConversationStore {

    private final ConversationRepository conversations;
    private final ChatMessageRepository messages;
    private final JdbcClient jdbc;
    private final AssistantProperties properties;
    private final Clock clock;

    ConversationStore(ConversationRepository conversations, ChatMessageRepository messages, JdbcClient jdbc,
                      AssistantProperties properties, Clock clock) {
        this.conversations = conversations;
        this.messages = messages;
        this.jdbc = jdbc;
        this.properties = properties;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<Conversation> list(UUID userId) {
        return conversations.findTop20ByUserIdOrderByUpdatedAtDesc(userId);
    }

    @Transactional(readOnly = true)
    public List<ChatMessage> messages(UUID userId, UUID conversationId) {
        return messages.findByConversationIdOrderByCreatedAt(find(userId, conversationId).getId());
    }

    @Transactional
    public void delete(UUID userId, UUID conversationId) {
        conversations.delete(find(userId, conversationId));   // the database deletes the messages with it
    }

    /** The last three, oldest first. */
    @Transactional(readOnly = true)
    List<ChatMessage> lastMessages(UUID userId, UUID conversationId) {
        return messages.findTop3ByConversationIdOrderByCreatedAtDesc(find(userId, conversationId).getId()).reversed();
    }

    /** One SQL statement counts and checks, so parallel questions cannot pass the limit together. */
    @Transactional
    void countQuestion(UUID userId) {
        int counted = jdbc.sql("""
                insert into chatbot_usage as usage (user_id, day, questions) values (:user, :day, 1)
                on conflict (user_id, day) do update set questions = usage.questions + 1
                where usage.questions < :limit""")
                .param("user", userId).param("day", LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC))
                .param("limit", properties.questionsPerDay()).update();
        if (counted == 0) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "CHAT_LIMIT_REACHED",
                    "You can ask " + properties.questionsPerDay() + " questions a day. Try again tomorrow.");
        }
    }

    @Transactional
    ChatMessage save(UUID userId, UUID conversationId, String question, Answer answer) {
        Instant now = clock.instant();
        Conversation conversation = conversationId == null
                ? conversations.save(new Conversation(userId, question, now)) : find(userId, conversationId);
        conversation.touch(now);
        return messages.save(new ChatMessage(conversation.getId(), question, answer.text(), answer.kind(),
                answer.sources(), now));
    }

    private Conversation find(UUID userId, UUID conversationId) {
        return conversations.findByIdAndUserId(conversationId, userId).orElseThrow(() -> new ApiException(
                HttpStatus.NOT_FOUND, "CONVERSATION_NOT_FOUND", "This conversation does not exist."));
    }
}
