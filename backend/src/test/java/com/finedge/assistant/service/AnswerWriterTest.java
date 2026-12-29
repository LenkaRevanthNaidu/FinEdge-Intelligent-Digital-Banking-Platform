package com.finedge.assistant.service;

import static com.finedge.assistant.domain.AnswerKind.ANSWERED;
import static com.finedge.assistant.domain.AnswerKind.NOT_FOUND;
import static com.finedge.assistant.domain.AnswerKind.PASSAGES;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import com.finedge.assistant.domain.Source;
import com.finedge.assistant.service.AnswerWriter.Answer;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;

class AnswerWriterTest {

    private static final List<Source> PASSAGES_FOUND = List.of(
            new Source(1, "Loans", "Late fee", "2%"), new Source(2, "Loans", "EMI", "Every month"));

    @Test
    void showsOnlyTheSourcesThatTheAnswerNames() {
        Answer answer = AnswerWriter.check("The fee is 2% [1].", PASSAGES_FOUND);
        assertThat(answer.kind()).isEqualTo(ANSWERED);
        assertThat(answer.sources()).extracting(Source::number).containsExactly(1);
    }

    @Test
    void understandsOtherWaysToCiteAndDropsNumbersThatDoNotExist() {
        Answer answer = AnswerWriter.check("One 【2】, two [1, 2], three [7].", PASSAGES_FOUND);
        assertThat(answer.text()).isEqualTo("One [2], two [1][2], three .");
        assertThat(answer.sources()).hasSize(2);
    }

    @Test
    void anAnswerWithoutASourceIsNotShown() {
        for (String invented : List.of("The fee is 5%.", "The fee is 5% [9].", "[1]")) {
            Answer answer = AnswerWriter.check(invented, PASSAGES_FOUND);
            assertThat(answer.kind()).isEqualTo(PASSAGES);
            assertThat(answer.text()).doesNotContain("5%");
        }
    }

    @Test
    void theLlmMayFindNothing() {
        assertThat(AnswerWriter.check("NOT_FOUND", PASSAGES_FOUND).kind()).isEqualTo(NOT_FOUND);
    }

    @Test
    void withoutAKeyThePassagesAreTheAnswer() {
        ChatClient chat = mock(ChatClient.class);
        AssistantProperties noKey = new AssistantProperties(new AssistantProperties.Llm(
                URI.create("http://localhost"), " ", "model", "", 100, Duration.ofSeconds(1)), 4, 0.3, 200, 30);
        Answer answer = new AnswerWriter(chat, null, noKey).write(UUID.randomUUID(), "Late fee?", List.of(), PASSAGES_FOUND);
        assertThat(answer.kind()).isEqualTo(PASSAGES);
        assertThat(answer.sources()).isEqualTo(PASSAGES_FOUND);
        verifyNoInteractions(chat);
    }
}
