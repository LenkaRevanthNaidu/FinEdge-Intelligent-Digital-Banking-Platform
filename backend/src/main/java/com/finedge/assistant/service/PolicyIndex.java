package com.finedge.assistant.service;

import com.finedge.assistant.domain.Source;
import java.nio.charset.StandardCharsets;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Lazy;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.DigestUtils;

/** Keeps the policy chunks in pgvector up to date and finds the ones that fit a question. */
@Component
class PolicyIndex {

    private static final Logger log = LoggerFactory.getLogger(PolicyIndex.class);
    private static final String FINGERPRINT = "fingerprint";
    private static final double CLEAR_MATCH = 0.45;
    private static final long LOCK = 18_001;   // any number that no other advisory lock uses

    private final PolicyLibrary library;
    private final VectorStore vectors;
    private final JdbcClient jdbc;
    private final TransactionTemplate transaction;
    private final AssistantProperties properties;

    PolicyIndex(PolicyLibrary library, @Lazy VectorStore vectors, JdbcClient jdbc, TransactionTemplate transaction,
                AssistantProperties properties) {
        this.library = library;
        this.vectors = vectors;
        this.jdbc = jdbc;
        this.transaction = transaction;
        this.properties = properties;
    }

    /** The bank must also run without its assistant, so a problem here is logged and does not stop the start. */
    @EventListener(ApplicationReadyEvent.class)
    void refreshOnStart() {
        try {
            refresh();
        } catch (RuntimeException | LinkageError ex) {   // LinkageError: the model's native library did not load
            log.error("The policy documents could not be indexed. The assistant may not find answers.", ex);
        }
    }

    /** Embeds the documents again only if their text changed since the last time. */
    void refresh() {
        List<Document> chunks = library.chunks();
        String fingerprint = DigestUtils.md5DigestAsHex(chunks.stream().map(Document::getText)
                .collect(Collectors.joining("\n\n")).getBytes(StandardCharsets.UTF_8));
        transaction.executeWithoutResult(status -> {
            // Two copies of the application that start together take turns.
            jdbc.sql("select pg_advisory_xact_lock(?)").param(LOCK).query((row, number) -> number).list();
            List<String> stored = jdbc.sql("select distinct metadata ->> 'fingerprint' from document_chunks")
                    .query(String.class).list();
            if (stored.equals(List.of(fingerprint))) {
                return;
            }
            // One transaction: a customer finds either all the old chunks or all the new ones.
            jdbc.sql("delete from document_chunks").update();
            vectors.add(chunks.stream().map(chunk -> chunk.mutate().metadata(FINGERPRINT, fingerprint).build()).toList());
            log.info("Indexed {} policy chunks", chunks.size());
        });
    }

    /**
     * The closest chunks, best first. A follow-up such as "and when is it added?" means little alone, so a question
     * without a clear match is also searched together with the question before it.
     */
    List<Source> search(String question, String previousQuestion) {
        List<Document> found = closestTo(question);
        boolean clear = !found.isEmpty() && found.getFirst().getScore() >= CLEAR_MATCH;
        if (previousQuestion != null && !clear) {
            found = Stream.concat(found.stream(), closestTo(previousQuestion + "\n" + question).stream())
                    .collect(Collectors.toMap(Document::getId, chunk -> chunk,
                            (one, other) -> one.getScore() >= other.getScore() ? one : other))
                    .values().stream().sorted(Comparator.comparing(Document::getScore).reversed())
                    .limit(properties.passages()).toList();
        }
        List<Document> best = found;
        return IntStream.range(0, best.size()).mapToObj(index -> toSource(index + 1, best.get(index))).toList();
    }

    private List<Document> closestTo(String text) {
        return vectors.similaritySearch(SearchRequest.builder().query(text).topK(properties.passages())
                .similarityThreshold(properties.minimumSimilarity()).build());
    }

    private static Source toSource(int number, Document chunk) {
        Map<String, Object> metadata = chunk.getMetadata();
        String text = chunk.getText();
        return new Source(number, (String) metadata.get(PolicyLibrary.DOCUMENT),
                (String) metadata.get(PolicyLibrary.SECTION), text.substring(text.indexOf('\n') + 1));
    }
}
