package com.aiassistant.service;

import com.aiassistant.dto.DocumentSearchResultDto;
import com.aiassistant.entity.DocumentChunkEntity;
import com.aiassistant.entity.DocumentEntity;
import com.aiassistant.repository.DocumentChunkRepository;
import com.aiassistant.repository.DocumentChunkRepository.ChunkVectorView;
import com.aiassistant.repository.DocumentRepository;

import dev.langchain4j.data.segment.TextSegment;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Stores documents, chunks and embeddings in PostgreSQL and searches them
 * by cosine similarity.
 */
@Service
public class VectorStoreService {

    private static final Logger log =
            LoggerFactory.getLogger(VectorStoreService.class);

    private final EmbeddingService embeddingService;

    private final DocumentRepository documentRepository;

    private final DocumentChunkRepository chunkRepository;

    public VectorStoreService(
            EmbeddingService embeddingService,
            DocumentRepository documentRepository,
            DocumentChunkRepository chunkRepository) {

        this.embeddingService = embeddingService;
        this.documentRepository = documentRepository;
        this.chunkRepository = chunkRepository;
    }

    // Saves the document and all of its chunks in one transaction
    @Transactional
    public void saveDocument(
            String documentId,
            String fileName,
            int pageCount,
            int characterCount,
            List<TextSegment> chunks,
            List<float[]> embeddings) {

        if (chunks == null || embeddings == null
                || chunks.size() != embeddings.size()) {
            throw new IllegalArgumentException(
                    "Chunks and embeddings must have the same size");
        }

        DocumentEntity document = documentRepository.save(
                new DocumentEntity(
                        documentId,
                        fileName,
                        pageCount,
                        characterCount
                )
        );

        List<DocumentChunkEntity> entities =
                new ArrayList<>(chunks.size());

        for (int i = 0; i < chunks.size(); i++) {
            entities.add(new DocumentChunkEntity(
                    document,
                    i,
                    chunks.get(i).text(),
                    embeddings.get(i)
            ));
        }

        chunkRepository.saveAll(entities);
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

        // Call the embedding model before touching the database
        float[] queryVector =
                embeddingService.generateEmbedding(query);

        // Step 1: score every stored vector (no chunk text is loaded)
        List<ChunkVectorView> vectors = chunkRepository.findAllVectors();

        List<ScoredChunk> scored = new ArrayList<>();
        int skipped = 0;

        for (ChunkVectorView view : vectors) {

            float[] embedding = view.getEmbedding();

            // Vectors from a different embedding model cannot be compared
            if (embedding == null
                    || embedding.length != queryVector.length) {
                skipped++;
                continue;
            }

            scored.add(new ScoredChunk(
                    view.getId(),
                    cosineSimilarity(queryVector, embedding)
            ));
        }

        if (skipped > 0) {
            log.warn("Skipped {} chunks whose embedding size differs from "
                    + "the current embedding model. Re-upload those "
                    + "documents.", skipped);
        }

        List<ScoredChunk> top = scored.stream()
                .sorted(Comparator.comparingDouble(
                        ScoredChunk::score
                ).reversed())
                .limit(topK)
                .toList();

        if (top.isEmpty()) {
            return List.of();
        }

        // Step 2: load text and file name for the best chunks only
        List<Long> ids = top.stream().map(ScoredChunk::id).toList();

        Map<Long, DocumentChunkEntity> chunksById = new HashMap<>();

        for (DocumentChunkEntity chunk :
                chunkRepository.findWithDocumentByIdIn(ids)) {
            chunksById.put(chunk.getId(), chunk);
        }

        List<DocumentSearchResultDto> results = new ArrayList<>();

        for (ScoredChunk best : top) {

            DocumentChunkEntity chunk = chunksById.get(best.id());

            if (chunk == null) {
                continue;
            }

            results.add(new DocumentSearchResultDto(
                    chunk.getDocument().getId(),
                    chunk.getDocument().getFileName(),
                    chunk.getChunkIndex(),
                    chunk.getContent(),
                    best.score()
            ));
        }

        return results;
    }

    private double cosineSimilarity(float[] a, float[] b) {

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

    private record ScoredChunk(Long id, double score) {}
}