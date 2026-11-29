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
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collection;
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

    private final double similarityThreshold;

    public VectorStoreService(
            EmbeddingService embeddingService,
            DocumentRepository documentRepository,
            DocumentChunkRepository chunkRepository,
            @Value("${rag.similarity-threshold:0.35}")
            double similarityThreshold) {

        if (similarityThreshold < -1.0 || similarityThreshold > 1.0) {
            throw new IllegalArgumentException(
                    "rag.similarity-threshold must be between -1.0 and 1.0");
        }

        this.embeddingService = embeddingService;
        this.documentRepository = documentRepository;
        this.chunkRepository = chunkRepository;
        this.similarityThreshold = similarityThreshold;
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
                    chunks.get(i).metadata().getInteger("pageNumber"),
                    chunks.get(i).text(),
                    embeddings.get(i)
            ));
        }

        chunkRepository.saveAll(entities);
    }

    // Searches every stored document
    public List<DocumentSearchResultDto> search(
            String query, int topK) {

        return search(query, topK, null);
    }

    // Searches only the given documents (all documents if null or empty)
    public List<DocumentSearchResultDto> search(
            String query,
            int topK,
            Collection<String> documentIds) {

        if (query == null || query.isBlank()) {
            throw new IllegalArgumentException(
                    "Search query cannot be empty");
        }

        if (topK <= 0 || topK > 20) {
            throw new IllegalArgumentException(
                    "topK must be between 1 and 20");
        }

        boolean scoped = documentIds != null && !documentIds.isEmpty();

        // Generate query embedding
        float[] queryVector =
                embeddingService.generateEmbedding(query);

        // Fetch stored vectors without loading chunk text
        List<ChunkVectorView> vectors = scoped
                ? chunkRepository.findVectorsByDocumentIds(documentIds)
                : chunkRepository.findAllVectors();

        List<ScoredChunk> scored = new ArrayList<>();
        int skipped = 0;
        double bestScore = -1.0;

        for (ChunkVectorView view : vectors) {

            float[] embedding = view.getEmbedding();

            // Skip incompatible embedding dimensions
            if (embedding == null ||
                    embedding.length != queryVector.length) {
                skipped++;
                continue;
            }

            double score = cosineSimilarity(
                    queryVector,
                    embedding
            );

            bestScore = Math.max(bestScore, score);

            // Apply minimum similarity threshold
            if (score >= similarityThreshold) {
                scored.add(new ScoredChunk(view.getId(), score));
            }
        }

        if (skipped > 0) {
            log.warn(
                    "Skipped {} chunks with incompatible embedding dimensions",
                    skipped
            );
        }

        // Sort by highest similarity and retrieve top K
        List<ScoredChunk> top = scored.stream()
                .sorted(Comparator.comparingDouble(
                        ScoredChunk::score
                ).reversed())
                .limit(topK)
                .toList();

        // Always logged, so you can see why nothing was retrieved
        log.info(
                "RAG search: scope={}, vectors={}, bestScore={}, "
                        + "threshold={}, eligible={}, returned={}",
                scoped ? documentIds.size() + " document(s)" : "all documents",
                vectors.size(),
                String.format("%.3f", bestScore),
                similarityThreshold,
                scored.size(),
                top.size()
        );

        if (top.isEmpty()) {
            return List.of();
        }

        // Fetch actual chunk content only for matching IDs
        List<Long> ids = top.stream()
                .map(ScoredChunk::id)
                .toList();

        Map<Long, DocumentChunkEntity> chunksById =
                new HashMap<>();

        for (DocumentChunkEntity chunk :
                chunkRepository.findWithDocumentByIdIn(ids)) {

            chunksById.put(chunk.getId(), chunk);
        }

        List<DocumentSearchResultDto> results =
                new ArrayList<>();

        for (ScoredChunk best : top) {

            DocumentChunkEntity chunk =
                    chunksById.get(best.id());

            if (chunk == null) {
                continue;
            }

            results.add(new DocumentSearchResultDto(
                    chunk.getDocument().getId(),
                    chunk.getDocument().getFileName(),
                    chunk.getChunkIndex(),
                    chunk.getContent(),
                    best.score(),
                    chunk.getPageNumber()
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