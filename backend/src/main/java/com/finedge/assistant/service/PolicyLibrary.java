package com.finedge.assistant.service;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.ai.document.Document;
import org.springframework.ai.reader.markdown.MarkdownDocumentReader;
import org.springframework.ai.reader.markdown.config.MarkdownDocumentReaderConfig;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.boot.convert.DurationStyle;
import org.springframework.core.env.Environment;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Component;

/** Reads the policy documents and cuts them into chunks: one per section, and more when a section is long. */
@Component
class PolicyLibrary {

    static final String DOCUMENT = "document";
    static final String SECTION = "section";

    /** {money:finedge.loans.minimum-amount} takes the value from application.yml, so policy and code always agree. */
    private static final Pattern SETTING = Pattern.compile("\\{(money|number|share|time):([\\w.-]+)}");

    private final Environment settings;
    private final TokenTextSplitter splitter;

    PolicyLibrary(Environment settings, AssistantProperties properties) {
        this.settings = settings;
        this.splitter = TokenTextSplitter.builder().withChunkSize(properties.chunkTokens())
                .withMinChunkSizeChars(100).build();
    }

    List<Document> chunks() {
        try {
            Resource[] files = new PathMatchingResourcePatternResolver().getResources("classpath:policies/*.md");
            // A fixed order, so the same documents always give the same fingerprint.
            Arrays.sort(files, Comparator.comparing(Resource::getFilename));
            List<Document> chunks = new ArrayList<>();
            for (Resource file : files) {
                chunks.addAll(chunksOf(fillIn(file.getContentAsString(StandardCharsets.UTF_8))));
            }
            return chunks;
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    private List<Document> chunksOf(String markdown) {
        String document = markdown.lines().findFirst().orElseThrow().replaceFirst("^# ", "");
        // The reader gives one Document per heading and puts the heading into the metadata as "title".
        List<Document> sections = new MarkdownDocumentReader(
                new ByteArrayResource(markdown.getBytes(StandardCharsets.UTF_8)),
                MarkdownDocumentReaderConfig.defaultConfig()).get();
        return splitter.split(sections).stream().map(piece -> {
            String section = (String) piece.getMetadata().get("title");
            // The headings are part of the meaning, so they are embedded together with the text.
            return new Document(document + " - " + section + "\n" + piece.getText(),
                    Map.of(DOCUMENT, document, SECTION, section));
        }).toList();
    }

    String fillIn(String text) {
        return SETTING.matcher(text).replaceAll(match -> {
            String value = settings.getRequiredProperty(match.group(2));
            return switch (match.group(1)) {
                case "money" -> rupees(new BigDecimal(value));
                case "share" -> plain(new BigDecimal(value).movePointRight(2));
                case "time" -> inWords(DurationStyle.detectAndParse(value));
                default -> plain(new BigDecimal(value));
            };
        });
    }

    /** 100000.00 becomes ₹1,00,000. Java's NumberFormat cannot group digits the Indian way. */
    private static String rupees(BigDecimal amount) {
        String[] parts = plain(amount).split("\\.");
        return "₹" + parts[0].replaceAll("(\\d)(?=(\\d\\d)+\\d$)", "$1,") + (parts.length > 1 ? "." + parts[1] : "");
    }

    private static String plain(BigDecimal number) {
        return number.stripTrailingZeros().toPlainString();
    }

    private static String inWords(Duration time) {
        return time.toMinutesPart() == 0 ? time.toHours() + " hours" : time.toMinutes() + " minutes";
    }
}
