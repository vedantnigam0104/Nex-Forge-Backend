
package com.aiassistant.service;

import com.aiassistant.dto.DocumentSearchResultDto;
import com.aiassistant.entity.DocumentEntity;
import com.aiassistant.repository.DocumentChunkRepository;
import com.aiassistant.repository.DocumentChunkRepository.ChunkTextView;
import com.aiassistant.repository.DocumentRepository;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;

@Service
public class RagService {

    private final VectorStoreService vectorStore;

    private final DocumentRepository documentRepository;

    private final DocumentChunkRepository chunkRepository;

    // Upper limit for the document text sent to the model for overviews
    private final int maxContextChars;

    public RagService(
            VectorStoreService vectorStore,
            DocumentRepository documentRepository,
            DocumentChunkRepository chunkRepository,
            @Value("${rag.max-context-chars:6000}") int maxContextChars) {

        this.vectorStore = vectorStore;
        this.documentRepository = documentRepository;
        this.chunkRepository = chunkRepository;
        this.maxContextChars = maxContextChars;
    }

    // Normal semantic retrieval for the authenticated user's documents
    public String retrieveContext(
            String question,
            int topK,
            String userId) {

        return retrieveContext(question, topK, null, userId);
    }

    // Semantic retrieval limited to specific documents owned by the user
    public String retrieveContext(
            String question,
            int topK,
            List<String> documentIds,
            String userId) {

        validateUserId(userId);

        List<DocumentSearchResultDto> results =
                vectorStore.search(question, topK, documentIds, userId);

        if (results.isEmpty()) {
            return "";
        }

        StringBuilder context = new StringBuilder();

        for (DocumentSearchResultDto result : results) {

            context.append("\n--- Retrieved Document Chunk ---\n");

            context.append("Source: ")
                    .append(result.fileName())
                    .append("\n");

            context.append("Chunk Index: ")
                    .append(result.chunkIndex())
                    .append("\n");

            if (result.pageNumber() != null) {
                context.append("PDF Page: ")
                        .append(result.pageNumber())
                        .append("\n");
            }

            context.append("Content:\n")
                    .append(result.text())
                    .append("\n");
        }

        return context.toString();
    }

    // Context for "summarize / what is this PDF about" questions.
    // Only retrieves documents owned by the authenticated user.
    @Transactional(readOnly = true)
    public String retrieveOverviewContext(
            List<String> documentIds,
            String userId) {

        validateUserId(userId);

        List<DocumentEntity> documents;

        // No document IDs: use the latest document uploaded by this user
        if (documentIds == null || documentIds.isEmpty()) {

            documents = documentRepository
                    .findTopByOwner_IdOrderByUploadedAtDesc(userId)
                    .map(List::of)
                    .orElse(List.of());

        } else {

            // Explicit IDs: retrieve only documents belonging to this user
            documents = documentRepository
                    .findAllByIdInAndOwner_Id(documentIds, userId);

            // Do not silently ignore documents that belong to another user
            long requestedCount = documentIds.stream()
                    .distinct()
                    .count();

            if (documents.size() != requestedCount) {
                throw new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "One or more documents were not found"
                );
            }
        }

        if (documents.isEmpty()) {
            return "";
        }

        documents = documents.stream()
                .sorted(
                        Comparator.comparing(
                                DocumentEntity::getUploadedAt,
                                Comparator.nullsLast(Comparator.naturalOrder())
                        )
                )
                .toList();

        int budgetPerDocument = Math.max(
                1,
                maxContextChars / documents.size()
        );

        StringBuilder context = new StringBuilder();

        for (DocumentEntity document : documents) {

            appendDocumentOverview(
                    context,
                    document,
                    budgetPerDocument,
                    userId
            );

            // Enforce the overall context character limit
            if (context.length() >= maxContextChars) {
                break;
            }
        }

        if (context.length() > maxContextChars) {
            return context.substring(0, maxContextChars);
        }

        return context.toString();
    }

    private void appendDocumentOverview(
            StringBuilder context,
            DocumentEntity document,
            int budget,
            String userId) {

        // Fetch chunks only if their document belongs to this user
        List<ChunkTextView> chunks =
                chunkRepository
                        .findByDocument_IdAndDocument_Owner_IdOrderByChunkIndexAsc(
                                document.getId(),
                                userId
                        );

        if (chunks.isEmpty()) {
            return;
        }

        int totalChars = chunks.stream()
                .mapToInt(chunk -> chunk.getContent().length())
                .sum();

        // Long documents: sample chunks across the document
        // instead of retrieving only the first pages
        int stride = Math.max(
                1,
                (int) Math.ceil((double) totalChars / budget)
        );

        context.append("\nDOCUMENT: ")
                .append(document.getFileName())
                .append("\n");

        context.append("TOTAL PAGES: ")
                .append(document.getPageCount())
                .append("\n");

        if (stride > 1) {
            context.append(
                    "(The document is long, so only a sample "
                            + "of its content is shown.)\n"
            );
        }

        int used = 0;

        for (int i = 0; i < chunks.size(); i += stride) {

            ChunkTextView chunk = chunks.get(i);

            String content = chunk.getContent();

            int remaining = budget - used;

            if (remaining <= 0) {
                break;
            }

            // Do not exceed this document's context budget
            if (content.length() > remaining) {
                content = content.substring(0, remaining);
            }

            context.append("\n--- Document Excerpt ---\n");

            if (chunk.getPageNumber() != null) {
                context.append("PDF Page: ")
                        .append(chunk.getPageNumber())
                        .append("\n");
            }

            context.append(content).append("\n");

            used += content.length();
        }
    }

    private void validateUserId(String userId) {

        if (userId == null || userId.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "Authenticated user is required"
            );
        }
    }
}
