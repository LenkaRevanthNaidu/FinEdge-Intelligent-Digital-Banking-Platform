package com.finedge.assistant.service;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** Typed view of finedge.assistant.* in application.yml. */
@Validated
@ConfigurationProperties("finedge.assistant")
public record AssistantProperties(
        @NotNull @Valid Llm llm,
        @Positive int passages,
        @DecimalMin("0") @DecimalMax("1") double minimumSimilarity,
        @Positive int chunkTokens,
        @Positive int questionsPerDay) {

    /** Any service that understands OpenAI's request format. Without a key only the search works. */
    public record Llm(
            @NotNull URI baseUrl,
            String apiKey,
            @NotBlank String model,
            String reasoningEffort,
            @Positive int maxTokens,
            @NotNull Duration timeout) {

        public Llm {
            apiKey = apiKey == null ? "" : apiKey.strip();
            reasoningEffort = reasoningEffort == null ? "" : reasoningEffort.strip();
        }

        public boolean enabled() {
            return !apiKey.isEmpty();
        }

        /** A record prints every field by default. The key is a secret. */
        @Override
        public String toString() {
            return "Llm[baseUrl=" + baseUrl + ", model=" + model + ", enabled=" + enabled() + "]";
        }
    }
}
