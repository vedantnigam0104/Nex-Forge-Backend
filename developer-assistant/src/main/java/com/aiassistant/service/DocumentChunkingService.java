
package com.aiassistant.service;

import dev.langchain4j.data.document.Document;
import dev.langchain4j.data.document.Metadata;
import dev.langchain4j.data.document.DocumentSplitter;
import dev.langchain4j.data.document.splitter.DocumentSplitters;
import dev.langchain4j.data.segment.TextSegment;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
public class DocumentChunkingService {

    private final int chunkSize;
    private final int chunkOverlap;

    public DocumentChunkingService(
            @Value("${rag.chunk-size:1200}") int chunkSize,
            @Value("${rag.chunk-overlap:200}") int chunkOverlap) {

        if (chunkSize <= 0 || chunkOverlap < 0
                || chunkOverlap >= chunkSize) {

            throw new IllegalArgumentException(
                    "Invalid chunking configuration"
            );
        }

        this.chunkSize = chunkSize;
        this.chunkOverlap = chunkOverlap;
    }

    public List<TextSegment> chunkDocument(
            String documentId,
            String fileName,
            int pageCount,
            List<String> pageTexts) {

        if (pageTexts == null || pageTexts.isEmpty()) {
            throw new IllegalArgumentException(
                    "Document pages cannot be empty");
        }

        DocumentSplitter splitter =
                DocumentSplitters.recursive(
                        chunkSize,
                        chunkOverlap
                );

        List<TextSegment> chunks = new ArrayList<>();

        int chunkIndex = 0;

        for (int pageIndex = 0;
             pageIndex < pageTexts.size();
             pageIndex++) {

            String pageText = pageTexts.get(pageIndex);

            if (pageText == null || pageText.isBlank()) {
                continue;
            }

            int pageNumber = pageIndex + 1;

            Metadata metadata = new Metadata()
                    .put("documentId", documentId)
                    .put("fileName", fileName)
                    .put("pageCount", pageCount)
                    .put("pageNumber", pageNumber);

            // Create a separate document for each PDF page
            Document pageDocument =
                    Document.from(pageText, metadata);

            List<TextSegment> pageSegments =
                    splitter.split(pageDocument);

            for (TextSegment segment : pageSegments) {

                Metadata chunkMetadata = segment.metadata()
                        .copy()
                        .put("chunkIndex", chunkIndex)
                        .put("pageNumber", pageNumber);

                chunks.add(TextSegment.from(
                        segment.text(),
                        chunkMetadata
                ));

                chunkIndex++;
            }
        }

        if (chunks.isEmpty()) {
            throw new IllegalArgumentException(
                    "No extractable text found in PDF pages");
        }

        return List.copyOf(chunks);
    }
}
