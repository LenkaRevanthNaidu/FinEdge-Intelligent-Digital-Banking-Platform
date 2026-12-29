package com.finedge.assistant.service;

import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.onnx.allminilml6v2q.AllMiniLmL6V2QuantizedEmbeddingModel;
import java.util.List;
import java.util.stream.IntStream;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;

/**
 * Turns text into 384 numbers inside this application: no key, no cost, no internet. An adapter: LangChain4j ships
 * the model file and runs it, and the rest of FinEdge sees only Spring AI's EmbeddingModel.
 */
class LocalEmbeddingModel implements EmbeddingModel {

    static final int DIMENSIONS = 384;

    private final AllMiniLmL6V2QuantizedEmbeddingModel model = new AllMiniLmL6V2QuantizedEmbeddingModel();

    @Override
    public EmbeddingResponse call(EmbeddingRequest request) {
        List<TextSegment> texts = request.getInstructions().stream().map(TextSegment::from).toList();
        var vectors = model.embedAll(texts).content();
        return new EmbeddingResponse(IntStream.range(0, vectors.size())
                .mapToObj(index -> new Embedding(vectors.get(index).vector(), index)).toList());
    }

    @Override
    public float[] embed(Document document) {
        return embed(document.getText());
    }

    @Override
    public int dimensions() {
        return DIMENSIONS;
    }
}
