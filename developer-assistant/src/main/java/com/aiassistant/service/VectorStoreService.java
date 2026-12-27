
package com.aiassistant.service;

import com.aiassistant.dto.DocumentSearchResultDto;
import com.aiassistant.entity.DocumentChunkEntity;
import com.aiassistant.entity.DocumentEntity;
import com.aiassistant.entity.UserEntity;

import com.aiassistant.repository.DocumentChunkRepository;
import com.aiassistant.repository.DocumentChunkRepository.ChunkVectorView;
import com.aiassistant.repository.DocumentRepository;
import com.aiassistant.repository.UserRepository;

import dev.langchain4j.data.segment.TextSegment;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class VectorStoreService {

    private static final Logger log =
            LoggerFactory.getLogger(VectorStoreService.class);

    private final EmbeddingService embeddingService;

    private final DocumentRepository documentRepository;

    private final DocumentChunkRepository chunkRepository;

    private final UserRepository userRepository;

    private final double similarityThreshold;

    public VectorStoreService(
            EmbeddingService embeddingService,
            DocumentRepository documentRepository,
            DocumentChunkRepository chunkRepository,
            UserRepository userRepository,
            @Value("${rag.similarity-threshold:0.35}")
            double similarityThreshold) {

        if (similarityThreshold < -1.0 || similarityThreshold > 1.0) {
            throw new IllegalArgumentException(
                    "rag.similarity-threshold must be between -1.0 and 1.0");
        }

        this.embeddingService = embeddingService;
        this.documentRepository = documentRepository;
        this.chunkRepository = chunkRepository;
        this.userRepository = userRepository;
        this.similarityThreshold = similarityThreshold;
    }

    // =========================================================
    // SAVE DOCUMENT WITH OWNER
    // =========================================================

    @Transactional
    public void saveDocument(
            String documentId,
            String userId,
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

        // Find the authenticated user.
        UserEntity owner = userRepository
                .findByIdAndEnabledTrue(userId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.UNAUTHORIZED,
                        "User account is unavailable"
                ));

        // Create document with its owner.
        DocumentEntity document = documentRepository.save(
                new DocumentEntity(
                        documentId,
                        owner,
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

        log.info(
                "Document saved: documentId={}, userId={}, chunks={}",
                documentId,
                userId,
                entities.size()
        );
    }

    // =========================================================
    // SEARCH DOCUMENTS WITH USER OWNERSHIP
    // =========================================================

    @Transactional(readOnly = true)
    public List<DocumentSearchResultDto> search(
            String query,
            int topK,
            Collection<String> documentIds,
            String userId) {

        // Validate user ID.
        if (userId == null || userId.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "Authenticated user is required"
            );
        }

        // Validate query.
        if (query == null || query.isBlank()) {
            throw new IllegalArgumentException(
                    "Search query cannot be empty");
        }

        // Validate topK.
        if (topK <= 0 || topK > 20) {
            throw new IllegalArgumentException(
                    "topK must be between 1 and 20");
        }

        // Validate explicitly requested documents.
        boolean scoped = documentIds != null && !documentIds.isEmpty();

        if (scoped) {

            if (documentIds.stream().anyMatch(
                    id -> id == null || id.isBlank())) {

                throw new IllegalArgumentException(
                        "Document IDs cannot contain empty values");
            }

            // Only allow document IDs owned by this user.
            List<DocumentEntity> ownedDocuments =
                    documentRepository.findAllByIdInAndOwner_Id(
                            documentIds,
                            userId
                    );

            if (ownedDocuments.size() != documentIds.size()) {
                throw new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "One or more documents were not found"
                );
            }
        }

        // Generate query embedding.
        float[] queryVector =
                embeddingService.generateEmbedding(query);

        // IMPORTANT:
        // Retrieve embeddings ONLY from the authenticated user's documents.
        List<ChunkVectorView> vectors = scoped
                ? chunkRepository.findVectorsByOwnerAndDocumentIds(
                userId,
                documentIds
        )
                : chunkRepository.findVectorsByOwner(userId);

        List<ScoredChunk> scored = new ArrayList<>();

        int skipped = 0;

        double bestScore = -1.0;

        // Calculate similarity.
        for (ChunkVectorView view : vectors) {

            float[] embedding = view.getEmbedding();

            // Skip incompatible embedding dimensions.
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

            // Apply minimum similarity threshold.
            if (score >= similarityThreshold) {

                scored.add(new ScoredChunk(
                        view.getId(),
                        score
                ));
            }
        }

        if (skipped > 0) {

            log.warn(
                    "Skipped {} chunks with incompatible embedding dimensions",
                    skipped
            );
        }

        // Sort by highest similarity and retrieve top K.
        List<ScoredChunk> top = scored.stream()
                .sorted(Comparator.comparingDouble(
                        ScoredChunk::score
                ).reversed())
                .limit(topK)
                .toList();

        log.info(
                "RAG search: userId={}, scope={}, vectors={}, bestScore={}, "
                        + "threshold={}, eligible={}, returned={}",

                userId,

                scoped
                        ? documentIds.size() + " document(s)"
                        : "user's documents",

                vectors.size(),

                String.format("%.3f", bestScore),

                similarityThreshold,

                scored.size(),

                top.size()
        );

        if (top.isEmpty()) {
            return List.of();
        }

        // Extract matching chunk IDs.
        List<Long> ids = top.stream()
                .map(ScoredChunk::id)
                .toList();

        // Fetch actual chunk content ONLY for the authenticated user.
        Map<Long, DocumentChunkEntity> chunksById =
                new HashMap<>();

        for (DocumentChunkEntity chunk :
                chunkRepository.findWithDocumentByIdInAndOwner(
                        ids,
                        userId
                )) {

            chunksById.put(chunk.getId(), chunk);
        }

        // Build response.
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
                    chunk.getPageNumber(),
                    chunk.getStartSeconds(),
                    chunk.getEndSeconds()
            ));
        }

        return results;
    }

    // =========================================================
    // COSINE SIMILARITY
    // =========================================================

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

        return dotProduct /
                (Math.sqrt(normA) * Math.sqrt(normB));
    }

    private record ScoredChunk(Long id, double score) {}

}
