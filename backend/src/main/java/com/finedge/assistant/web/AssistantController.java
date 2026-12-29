package com.finedge.assistant.web;

import com.finedge.assistant.domain.AnswerKind;
import com.finedge.assistant.domain.ChatMessage;
import com.finedge.assistant.domain.Conversation;
import com.finedge.assistant.domain.Source;
import com.finedge.assistant.service.AssistantService;
import com.finedge.assistant.service.ConversationStore;
import com.finedge.common.web.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/assistant")
@PreAuthorize("hasAuthority('CHAT_USE')")
class AssistantController {

    record AskRequest(UUID conversationId, @NotBlank @Size(max = 500) String question) {
    }

    record MessageView(UUID id, UUID conversationId, String question, String answer, AnswerKind kind,
                       List<Source> sources, Instant createdAt) {

        static MessageView of(ChatMessage message) {
            return new MessageView(message.getId(), message.getConversationId(), message.getQuestion(),
                    message.getAnswer(), message.getKind(), message.getSources(), message.getCreatedAt());
        }
    }

    record ConversationView(UUID id, String title, Instant updatedAt) {

        static ConversationView of(Conversation conversation) {
            return new ConversationView(conversation.getId(), conversation.getTitle(), conversation.getUpdatedAt());
        }
    }

    private final AssistantService assistant;
    private final ConversationStore conversations;

    AssistantController(AssistantService assistant, ConversationStore conversations) {
        this.assistant = assistant;
        this.conversations = conversations;
    }

    @PostMapping("/messages")
    @ResponseStatus(HttpStatus.CREATED)
    MessageView ask(@Valid @RequestBody AskRequest request, Authentication authentication) {
        return MessageView.of(assistant.ask(CurrentUser.id(authentication), request.conversationId(),
                request.question()));
    }

    @GetMapping("/conversations")
    List<ConversationView> conversations(Authentication authentication) {
        return conversations.list(CurrentUser.id(authentication)).stream().map(ConversationView::of).toList();
    }

    @GetMapping("/conversations/{id}")
    List<MessageView> messages(@PathVariable UUID id, Authentication authentication) {
        return conversations.messages(CurrentUser.id(authentication), id).stream().map(MessageView::of).toList();
    }

    @DeleteMapping("/conversations/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable UUID id, Authentication authentication) {
        conversations.delete(CurrentUser.id(authentication), id);
    }
}
