package com.aiassistant.service;

import com.aiassistant.dto.DocumentSearchResultDto;
import com.aiassistant.entity.DocumentEntity;
import com.aiassistant.repository.DocumentChunkRepository;
import com.aiassistant.repository.DocumentChunkRepository.ChunkTextView;
import com.aiassistant.repository.DocumentRepository;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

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

    // Normal semantic retrieval (all documents)
    public String retrieveContext(String question, int topK) {
        return retrieveContext(question, topK, null);
    }

    // Semantic retrieval limited to the documents of one chat
    public String retrieveContext(
            String question,
            int topK,
            List<String> documentIds) {

        List<DocumentSearchResultDto> results =
                vectorStore.search(question, topK, documentIds);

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
    // Uses the given documents (or the latest upload) and never sends more
    // than maxContextChars, so it always fits into the model's context window.
    public String retrieveOverviewContext(List<String> documentIds) {

        List<DocumentEntity> documents;

        if (documentIds == null || documentIds.isEmpty()) {
            documents = documentRepository
                    .findTopByOrderByUploadedAtDesc()
                    .map(document -> List.of(document))
                    .orElse(List.of());
        } else {
            documents = documentRepository.findAllById(documentIds);
        }

        if (documents.isEmpty()) {
            return "";
        }

        documents = documents.stream()
                .sorted(Comparator.comparing(DocumentEntity::getUploadedAt))
                .toList();

        int budgetPerDocument =
                Math.max(1000, maxContextChars / documents.size());

        StringBuilder context = new StringBuilder();

        for (DocumentEntity document : documents) {
            appendDocumentOverview(context, document, budgetPerDocument);
        }

        return context.toString();
    }

    private void appendDocumentOverview(
            StringBuilder context,
            DocumentEntity document,
            int budget) {

        List<ChunkTextView> chunks =
                chunkRepository.findByDocument_IdOrderByChunkIndexAsc(
                        document.getId()
                );

        if (chunks.isEmpty()) {
            return;
        }

        int totalChars = 0;

        for (ChunkTextView chunk : chunks) {
            totalChars += chunk.getContent().length();
        }

        // Long documents: take every n-th chunk so the whole document
        // is represented instead of only its first pages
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
            context.append("(The document is long, so only a sample "
                    + "of its content is shown.)\n");
        }

        int used = 0;

        for (int i = 0; i < chunks.size(); i += stride) {

            ChunkTextView chunk = chunks.get(i);
            String content = chunk.getContent();

            if (used > 0 && used + content.length() > budget) {
                break;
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
}