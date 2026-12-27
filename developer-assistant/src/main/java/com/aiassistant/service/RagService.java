package com.aiassistant.service;

import com.aiassistant.dto.DocumentSearchResultDto;
import com.aiassistant.entity.DocumentEntity;
import com.aiassistant.enums.DocumentSourceType;
import com.aiassistant.enums.DocumentStatus;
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
import java.util.Locale;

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

            // Audio: where in the recording this was said
            if (result.startSeconds() != null) {
                context.append("Recording Time: ")
                        .append(formatTimeRange(
                                result.startSeconds(),
                                result.endSeconds()))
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

        if (document.getSourceType() == DocumentSourceType.AUDIO) {

            context.append("TYPE: Audio recording (speech transcript)\n");

            if (document.getDurationSeconds() != null) {
                context.append("DURATION: ")
                        .append(formatTime(document.getDurationSeconds()))
                        .append("\n");
            }

        } else {

            context.append("TOTAL PAGES: ")
                    .append(document.getPageCount())
                    .append("\n");
        }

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

            if (chunk.getStartSeconds() != null) {
                context.append("Recording Time: ")
                        .append(formatTimeRange(
                                chunk.getStartSeconds(),
                                chunk.getEndSeconds()))
                        .append("\n");
            }

            context.append(content).append("\n");

            used += content.length();
        }
    }

    /**
     * When a search finds nothing, this explains one common reason: a
     * recording in the chat is still being transcribed (or failed), so there
     * is nothing to search yet. Returns null when that is not the case.
     */
    @Transactional(readOnly = true)
    public String unavailableDocumentsNotice(
            List<String> documentIds,
            String userId) {

        validateUserId(userId);

        List<DocumentEntity> documents;

        if (documentIds == null || documentIds.isEmpty()) {

            documents = documentRepository
                    .findTopByOwner_IdOrderByUploadedAtDesc(userId)
                    .map(List::of)
                    .orElse(List.of());

        } else {

            documents = documentRepository
                    .findAllByIdInAndOwner_Id(documentIds, userId);
        }

        boolean processing = documents.stream()
                .anyMatch(d -> d.getStatus() == DocumentStatus.PROCESSING);

        if (processing) {
            return "A recording in this chat is still being transcribed, "
                    + "so it can't be searched yet. Try again in a minute "
                    + "or two.";
        }

        boolean failed = documents.stream()
                .anyMatch(d -> d.getStatus() == DocumentStatus.FAILED);

        if (failed) {
            return "A recording in this chat could not be transcribed, so "
                    + "there is nothing to search in it. Please upload it "
                    + "again.";
        }

        return null;
    }

    // 75 -> "01:15", 3725 -> "1:02:05"
    private static String formatTime(double seconds) {

        long total = Math.max(0L, Math.round(seconds));

        long hours = total / 3600;
        long minutes = (total % 3600) / 60;
        long secs = total % 60;

        return hours > 0
                ? String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, secs)
                : String.format(Locale.ROOT, "%02d:%02d", minutes, secs);
    }

    private static String formatTimeRange(double start, Double end) {

        String from = formatTime(start);

        return end == null ? from : from + " - " + formatTime(end);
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