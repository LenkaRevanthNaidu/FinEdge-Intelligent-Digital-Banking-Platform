package com.finedge.assistant.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.finedge.BankingIT;
import com.finedge.assistant.domain.AnswerKind;
import com.finedge.assistant.domain.ChatMessage;
import com.finedge.assistant.domain.Source;
import com.finedge.assistant.service.AnswerWriter.Answer;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.web.client.RestClient;

/**
 * Evaluation: asks the questions of assistant-quality.txt and gives a score. The search is measured in every build.
 * The answers need a real LLM, so they are measured only on request: -Dai.quality=true
 */
class AnswerQualityIT extends BankingIT {

    private static final Path REPORT = Path.of("target", "ai-quality.md");

    @Autowired
    private PolicyIndex policies;

    @Autowired
    private AccountTools tools;

    @Autowired
    private AssistantProperties properties;

    @Autowired
    private Environment settings;

    @Test
    void theSearchFindsTheRightSection() {
        int found = 0;
        int first = 0;
        List<String> missed = new ArrayList<>();
        List<QualityCase> cases = QualityCase.all();
        for (int index = 0; index < cases.size(); index++) {
            QualityCase wanted = cases.get(index);
            if (wanted.kind() != AnswerKind.ANSWERED) {
                continue;
            }
            List<String> sections = policies.search(wanted.question(),
                            wanted.followUp() ? cases.get(index - 1).question() : null)
                    .stream().map(Source::section).toList();
            if (!sections.contains(wanted.section())) {
                missed.add(wanted.question() + " found " + sections);
                continue;
            }
            found++;
            first += sections.getFirst().equals(wanted.section()) ? 1 : 0;
        }
        System.out.printf("Search quality: %d of %d found, %d of them in first place%n",
                found, found + missed.size(), first);
        assertThat(missed).isEmpty();
    }

    /** Uses the LLM of your .env. Each question is one call, so 20 of Groq's daily limit. */
    @Test
    @EnabledIfSystemProperty(named = "ai.quality", matches = "true")
    void theAnswersAreRight() throws Exception {
        AssistantProperties real = realLlm();
        assertThat(real.llm().enabled()).as("AI_API_KEY in .env").isTrue();
        AnswerWriter writer = new AnswerWriter(new AssistantConfig().chatClient(RestClient.builder(), real), tools, real);
        Duration pause = Duration.ofSeconds(Long.getLong("ai.quality.pause",
                real.llm().baseUrl().getHost().equals("localhost") ? 0 : 12));   // Groq limits tokens per minute
        Holder asha = holder("1234.50");
        UUID userId = jdbc.sql("select user_id from customers where id = ?").param(UUID.fromString(asha.customerId()))
                .query(UUID.class).single();

        List<QualityCase> cases = QualityCase.all();
        StringBuilder rows = new StringBuilder();
        int good = 0;
        ChatMessage previous = null;
        for (QualityCase wanted : cases) {
            List<ChatMessage> earlier = wanted.followUp() ? List.of(previous) : List.of();
            Answer answer = writer.write(userId, wanted.question(), earlier,
                    policies.search(wanted.question(), wanted.followUp() ? previous.getQuestion() : null));
            String problem = wanted.problemWith(answer);
            good += problem.isEmpty() ? 1 : 0;
            rows.append("| %s | %s | %s |%n".formatted(problem.isEmpty() ? "good" : "**" + problem + "**",
                    wanted.question(), answer.text().replace("\n", "<br>").replace("|", "\\|")));
            previous = new ChatMessage(UUID.randomUUID(), wanted.question(), answer.text(), answer.kind(),
                    answer.sources(), Instant.now());
            Thread.sleep(pause);
        }
        int percent = 100 * good / cases.size();
        String score = "%d of %d answers are good (%d%%) with %s".formatted(good, cases.size(), percent,
                real.llm().model());
        Files.writeString(REPORT, "# " + score + "\n\n| Result | Question | Answer |\n|---|---|---|\n" + rows);
        System.out.println("Answer quality: " + score + ". See backend/" + REPORT);
        assertThat(percent).as(score).isGreaterThanOrEqualTo(Integer.getInteger("ai.quality.minimum", 80));
    }

    /** The other tests replace the LLM with a fake one, so read the real settings again. */
    private AssistantProperties realLlm() {
        AssistantProperties.Llm fake = properties.llm();
        return new AssistantProperties(new AssistantProperties.Llm(
                URI.create(settings.getProperty("AI_BASE_URL", "https://api.groq.com/openai")),
                settings.getProperty("AI_API_KEY"), settings.getProperty("AI_MODEL", fake.model()),
                settings.getProperty("AI_REASONING_EFFORT", fake.reasoningEffort()), fake.maxTokens(), fake.timeout()),
                properties.passages(), properties.minimumSimilarity(), properties.chunkTokens(),
                properties.questionsPerDay());
    }
}
