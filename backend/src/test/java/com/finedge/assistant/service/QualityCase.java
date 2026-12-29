package com.finedge.assistant.service;

import com.finedge.assistant.domain.AnswerKind;
import com.finedge.assistant.service.AnswerWriter.Answer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.core.io.ClassPathResource;

/** One line of assistant-quality.txt: a question and what a good answer looks like. */
record QualityCase(String question, boolean followUp, AnswerKind kind, String section, List<String> facts) {

    static List<QualityCase> all() {
        try {
            return new ClassPathResource("assistant-quality.txt").getContentAsString(StandardCharsets.UTF_8).lines()
                    .filter(line -> !line.isBlank() && !line.startsWith("#")).map(QualityCase::parse).toList();
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    static QualityCase parse(String line) {
        String[] parts = line.split("\\|");
        String question = parts[0].strip();
        String facts = parts[3].strip();
        return new QualityCase(question.replaceFirst("^> *", ""), question.startsWith(">"),
                AnswerKind.valueOf(parts[1].strip()), parts[2].strip(),
                facts.equals("-") ? List.of() : Arrays.stream(facts.split(";")).map(String::strip).toList());
    }

    /** What is wrong with the answer, or "" for a good one. */
    String problemWith(Answer answer) {
        if (answer.kind() != kind) {
            return "expected " + kind + ", got " + answer.kind();
        }
        if (kind == AnswerKind.ANSWERED
                && answer.sources().stream().noneMatch(source -> source.section().equals(section))) {
            return "did not name the section " + section;
        }
        // ₹2,00,000 and 200,000 are the same amount.
        String text = answer.text().replaceAll("(?<=\\d),(?=\\d)", "");
        return facts.stream().filter(fact -> !containsWord(text, fact)).findFirst()
                .map(fact -> "does not say " + fact).orElse("");
    }

    /** Whole words only, so 3 is not found in 30 and not in 3.5. */
    private static boolean containsWord(String text, String fact) {
        return Pattern.compile("(?<![\\w.])" + Pattern.quote(fact) + "(?!\\w|\\.\\d)", Pattern.CASE_INSENSITIVE)
                .matcher(text).find();
    }
}
