
package com.aiassistant.service;

import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.output.Response;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class EmbeddingService {

    private final EmbeddingModel embeddingModel;

    public EmbeddingService(EmbeddingModel embeddingModel) {
        this.embeddingModel = embeddingModel;
    }

    public List<float[]> generateEmbeddings(List<TextSegment> chunks) {

        if (chunks == null || chunks.isEmpty()) {
            throw new IllegalArgumentException("Chunks cannot be empty");
        }

        Response<List<Embedding>> response =
                embeddingModel.embedAll(chunks);

        if (response.content().size() != chunks.size()) {
            throw new IllegalStateException(
                    "Number of embeddings does not match number of chunks"
            );
        }

        return response.content()
                .stream()
                .map(Embedding::vector)
                .toList();
    }

    public String getModelName() {
        return embeddingModel.modelName();
    }

    public float[] generateEmbedding(String text) {

        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("Search text cannot be empty");
        }

        return embeddingModel.embed(text)
                .content()
                .vector();
    }
}
