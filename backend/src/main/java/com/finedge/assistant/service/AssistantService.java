package com.finedge.assistant.service;

import com.finedge.assistant.domain.AnswerKind;
import com.finedge.assistant.domain.ChatMessage;
import com.finedge.assistant.domain.Source;
import com.finedge.assistant.service.AnswerWriter.Answer;
import com.finedge.common.error.ApiException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * RAG in three steps: find the passages, let the LLM write from them or choose a tool, save the result. Not one big transaction,
 * because the LLM can take seconds and a transaction would hold a database connection all that time.
 */
@Service
public class AssistantService {

    private static final Logger log = LoggerFactory.getLogger(AssistantService.class);

    private final ConversationStore conversations;
    private final PolicyIndex policies;
    private final AnswerWriter writer;

    AssistantService(ConversationStore conversations, PolicyIndex policies, AnswerWriter writer) {
        this.conversations = conversations;
        this.policies = policies;
        this.writer = writer;
    }

    /** Without a conversation id a new conversation starts. */
    public ChatMessage ask(UUID userId, UUID conversationId, String typed) {
        String question = PersonalData.mask(typed.strip());
        List<ChatMessage> earlier = conversationId == null ? List.of()
                : conversations.lastMessages(userId, conversationId).stream()
                        .filter(message -> message.getKind() != AnswerKind.SMALL_TALK).toList();
        conversations.countQuestion(userId);
        Optional<String> friendly = SmallTalk.reply(question);
        if (friendly.isPresent()) {
            return conversations.save(userId, conversationId, question,
                    new Answer(AnswerKind.SMALL_TALK, friendly.get(), List.of()));
        }
        List<Source> passages = search(question, earlier.isEmpty() ? null : earlier.getLast().getQuestion());
        return conversations.save(userId, conversationId, question, writer.write(userId, question, earlier, passages));
    }

    private List<Source> search(String question, String previousQuestion) {
        try {
            return policies.search(question, previousQuestion);
        } catch (RuntimeException | LinkageError ex) {
            log.error("The policy search failed", ex);
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "ASSISTANT_UNAVAILABLE",
                    "The assistant is not available right now. The rest of the bank works as usual.");
        }
    }
}
