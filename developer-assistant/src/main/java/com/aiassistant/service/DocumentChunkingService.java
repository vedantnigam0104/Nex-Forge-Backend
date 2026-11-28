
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
            String extractedText) {

        if (extractedText == null || extractedText.isBlank()) {
            throw new IllegalArgumentException(
                    "Document text cannot be empty"
            );
        }

        // Attach document metadata
        Metadata metadata = new Metadata()
                .put("documentId", documentId)
                .put("fileName", fileName)
                .put("pageCount", pageCount);

        // Convert extracted text into a LangChain4j Document
        Document document = Document.from(
                extractedText,
                metadata
        );

        // Create recursive document splitter
        DocumentSplitter splitter =
                DocumentSplitters.recursive(
                        chunkSize,
                        chunkOverlap
                );

        // Split document into smaller segments
        List<TextSegment> segments = splitter.split(document);

        // Add our own chunk index to every segment
        List<TextSegment> chunks = new ArrayList<>();

        for (int i = 0; i < segments.size(); i++) {

            TextSegment segment = segments.get(i);

            Metadata chunkMetadata = segment.metadata()
                    .copy()
                    .put("chunkIndex", i);

            TextSegment chunk = TextSegment.from(
                    segment.text(),
                    chunkMetadata
            );

            chunks.add(chunk);
        }

        return List.copyOf(chunks);
    }
}
