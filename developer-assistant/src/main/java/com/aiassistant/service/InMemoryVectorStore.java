
package com.aiassistant.service;

import com.aiassistant.dto.DocumentSearchResultDto;
import dev.langchain4j.data.segment.TextSegment;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class InMemoryVectorStore {

    private final EmbeddingService embeddingService;

    // documentId -> its embedded chunks
    private final ConcurrentHashMap<String, List<VectorEntry>> store =
            new ConcurrentHashMap<>();

    public InMemoryVectorStore(EmbeddingService embeddingService) {
        this.embeddingService = embeddingService;
    }

    public void addDocument(
            String documentId,
            String fileName,
            List<TextSegment> chunks,
            List<float[]> embeddings) {

        if (chunks == null || embeddings == null
                || chunks.size() != embeddings.size()) {
            throw new IllegalArgumentException(
                    "Chunks and embeddings must have the same size");
        }

        List<VectorEntry> entries = new ArrayList<>();

        for (int i = 0; i < chunks.size(); i++) {

            TextSegment chunk = chunks.get(i);
            float[] vector = embeddings.get(i);

            entries.add(new VectorEntry(
                    documentId,
                    fileName,
                    i,
                    chunk.text(),
                    vector.clone()
            ));
        }

        store.put(documentId, List.copyOf(entries));
    }

    public List<DocumentSearchResultDto> search(
            String query, int topK) {

        if (query == null || query.isBlank()) {
            throw new IllegalArgumentException(
                    "Search query cannot be empty");
        }

        if (topK <= 0 || topK > 20) {
            throw new IllegalArgumentException(
                    "topK must be between 1 and 20");
        }

        float[] queryVector =
                embeddingService.generateEmbedding(query);

        List<DocumentSearchResultDto> results = new ArrayList<>();

        for (List<VectorEntry> documentEntries : store.values()) {

            for (VectorEntry entry : documentEntries) {

                double score = cosineSimilarity(
                        queryVector,
                        entry.embedding()
                );

                results.add(new DocumentSearchResultDto(
                        entry.documentId(),
                        entry.fileName(),
                        entry.chunkIndex(),
                        entry.text(),
                        score
                ));
            }
        }

        return results.stream()
                .sorted(Comparator.comparingDouble(
                        DocumentSearchResultDto::similarityScore
                ).reversed())
                .limit(topK)
                .toList();
    }

    private double cosineSimilarity(float[] a, float[] b) {

        if (a.length != b.length) {
            throw new IllegalArgumentException(
                    "Embedding dimensions do not match");
        }

        double dotProduct = 0.0;
        double normA = 0.0;
        double normB = 0.0;

        for (int i = 0; i < a.length; i++) {
            dotProduct += (double) a[i] * b[i];
            normA += (double) a[i] * a[i];
            normB += (double) b[i] * b[i];
        }

        if (normA == 0.0 || normB == 0.0) {
            return 0.0;
        }

        return dotProduct / (Math.sqrt(normA) * Math.sqrt(normB));
    }

    private record VectorEntry(
            String documentId,
            String fileName,
            int chunkIndex,
            String text,
            float[] embedding
    ) {}
}
