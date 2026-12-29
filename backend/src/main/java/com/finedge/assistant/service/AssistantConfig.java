package com.finedge.assistant.service;

import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.api.OpenAiApi;
import org.springframework.ai.tool.execution.DefaultToolExecutionExceptionProcessor;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.pgvector.PgVectorStore;
import org.springframework.ai.vectorstore.pgvector.PgVectorStore.PgDistanceType;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.retry.support.RetryTemplate;
import org.springframework.web.client.RestClient;

/** The three AI parts: embeddings, vector search and the LLM. Lazy ones cost no memory until the first use. */
@Configuration
class AssistantConfig {

    @Bean
    @Lazy
    EmbeddingModel embeddingModel() {
        return new LocalEmbeddingModel();
    }

    @Bean
    @Lazy
    VectorStore vectorStore(JdbcTemplate jdbc, EmbeddingModel embeddingModel) {
        return PgVectorStore.builder(jdbc, embeddingModel)
                .vectorTableName("document_chunks")
                .dimensions(LocalEmbeddingModel.DIMENSIONS)
                .distanceType(PgDistanceType.COSINE_DISTANCE)
                .initializeSchema(false)   // Flyway owns the schema
                .build();
    }

    /** AnswerWriter adds the read-only AccountTools to a question. There is no tool that changes anything. */
    @Bean
    ChatClient chatClient(RestClient.Builder http, AssistantProperties properties) {
        AssistantProperties.Llm llm = properties.llm();
        JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        requests.setReadTimeout(llm.timeout());
        OpenAiApi api = OpenAiApi.builder()
                .baseUrl(llm.baseUrl().toString())
                .apiKey(llm.enabled() ? llm.apiKey() : "not-set")   // never sent: AnswerWriter checks enabled()
                .restClientBuilder(http.requestFactory(requests))
                .build();
        OpenAiChatOptions options = OpenAiChatOptions.builder()
                .model(llm.model())
                .temperature(0.1)          // stay close to the text, no creative writing
                .maxTokens(llm.maxTokens())
                .reasoningEffort(llm.reasoningEffort().isEmpty() ? null : llm.reasoningEffort())
                .build();
        return ChatClient.create(OpenAiChatModel.builder().openAiApi(api).defaultOptions(options)
                // Spring AI repeats a failed call for minutes. A customer is waiting, so try once.
                .retryTemplate(RetryTemplate.builder().maxAttempts(1).build())
                // If a tool fails, stop. By default its error text would be sent to the LLM.
                .toolCallingManager(ToolCallingManager.builder().toolExecutionExceptionProcessor(
                        new DefaultToolExecutionExceptionProcessor(true)).build())
                .build());
    }
}
