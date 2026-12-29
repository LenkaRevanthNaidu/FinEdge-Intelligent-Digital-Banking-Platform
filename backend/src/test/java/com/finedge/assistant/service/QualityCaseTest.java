package com.finedge.assistant.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.finedge.assistant.domain.AnswerKind;
import com.finedge.assistant.domain.Source;
import com.finedge.assistant.service.AnswerWriter.Answer;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The judge must be right too, or its score means nothing. */
class QualityCaseTest {

    private final QualityCase dailyLimit =
            QualityCase.parse("How much in one day? | ANSWERED | Transfer limits | 200000");

    @Test
    void acceptsEveryWayToWriteAnAmount() {
        for (String text : List.of("At most ₹2,00,000 [1].", "200,000 rupees a day [1]", "It is 200000.")) {
            assertThat(dailyLimit.problemWith(answer(text, "Transfer limits"))).isEmpty();
        }
    }

    @Test
    void findsAWrongFactAWrongSourceAndAMissingAnswer() {
        assertThat(dailyLimit.problemWith(answer("At most ₹1,00,000 [1].", "Transfer limits"))).contains("200000");
        assertThat(dailyLimit.problemWith(answer("₹12,00,000 or 2000001", "Transfer limits"))).contains("200000");
        assertThat(dailyLimit.problemWith(answer("At most ₹2,00,000 [1].", "Savings"))).contains("section");
        assertThat(dailyLimit.problemWith(new Answer(AnswerKind.NOT_FOUND, "", List.of()))).contains("NOT_FOUND");
    }

    private static Answer answer(String text, String section) {
        return new Answer(AnswerKind.ANSWERED, text, List.of(new Source(1, "Policy", section, "")));
    }
}
