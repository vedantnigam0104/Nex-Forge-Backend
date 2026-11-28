
package com.aiassistant.service;

import com.aiassistant.dto.DocumentUploadResponse;

import com.aiassistant.dto.DocumentChunkDto;
import com.aiassistant.dto.DocumentChunksResponse;

import java.util.ArrayList;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import dev.langchain4j.data.segment.TextSegment;

import java.util.List;

@Service
public class DocumentService {

    private static final long MAX_FILE_SIZE =
            10 * 1024 * 1024;

    private static final int PREVIEW_LENGTH = 1000;

    private final DocumentChunkingService documentChunkingService;

    private final EmbeddingService embeddingService;

    private final InMemoryVectorStore vectorStore;

    // Temporary storage for extracted documents
    private final ConcurrentHashMap<String, StoredDocument>
            documents = new ConcurrentHashMap<>();

    public DocumentService(
            DocumentChunkingService documentChunkingService,
            EmbeddingService embeddingService,
            InMemoryVectorStore vectorStore) {

        this.documentChunkingService = documentChunkingService;
        this.embeddingService = embeddingService;
        this.vectorStore = vectorStore;
    }

    public DocumentUploadResponse uploadPdf(
            MultipartFile file) {

        // Validate empty file
        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Please upload a PDF file"
            );
        }

        // Validate file size
        if (file.getSize() > MAX_FILE_SIZE) {
            throw new ResponseStatusException(
                    HttpStatus.PAYLOAD_TOO_LARGE,
                    "PDF file cannot exceed 10 MB"
            );
        }

        // Validate filename
        String fileName = getSafeFileName(
                file.getOriginalFilename()
        );

        if (!fileName.toLowerCase().endsWith(".pdf")) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Only PDF files are supported"
            );
        }

        try {

            byte[] fileBytes = file.getBytes();

            // Validate actual PDF file signature
            if (!hasPdfSignature(fileBytes)) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Uploaded file is not a valid PDF"
                );
            }

            // Extract text from PDF
            String extractedText;

            int pageCount;

            try (PDDocument document =
                         Loader.loadPDF(fileBytes)) {

                pageCount = document.getNumberOfPages();

                PDFTextStripper stripper =
                        new PDFTextStripper();

                extractedText = stripper.getText(document)
                        .trim();
            }

            // Reject empty or scanned PDFs
            if (extractedText.isBlank()) {
                throw new ResponseStatusException(
                        HttpStatus.UNPROCESSABLE_ENTITY,
                        "No extractable text found. "
                                + "The PDF may contain scanned images. "
                                + "OCR support can be added later."
                );
            }

            String documentId = UUID.randomUUID().toString();

            List<TextSegment> chunks =
                    documentChunkingService.chunkDocument(
                            documentId,
                            fileName,
                            pageCount,
                            extractedText
                    );

// Generate embeddings for all chunks
            List<float[]> embeddings =
                    embeddingService.generateEmbeddings(chunks);

            vectorStore.addDocument(
                    documentId,
                    fileName,
                    chunks,
                    embeddings
            );

// Store document, chunks and embeddings
            StoredDocument storedDocument =
                    new StoredDocument(
                            fileName,
                            pageCount,
                            extractedText,
                            chunks,
                            embeddings
                    );

            // Verify embedding generation
            System.out.println("========== EMBEDDING TEST ==========");
            System.out.println("Total chunks: " + chunks.size());
            System.out.println("Total embeddings: " + embeddings.size());

            documents.put(documentId, storedDocument);

            // Generate text preview
            String preview = extractedText.substring(
                    0,
                    Math.min(
                            PREVIEW_LENGTH,
                            extractedText.length()
                    )
            );

            return new DocumentUploadResponse(
                    documentId,
                    fileName,
                    pageCount,
                    extractedText.length(),
                    preview,
                    "PDF uploaded and text extracted successfully"
            );

        } catch (ResponseStatusException ex) {

            throw ex;

        } catch (IOException ex) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Unable to read PDF. "
                            + "It may be corrupted or password-protected.",
                    ex
            );
        }
    }

    public DocumentChunksResponse getDocumentChunks(
            String documentId) {

        StoredDocument document = documents.get(documentId);

        if (document == null) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Document not found: " + documentId
            );
        }

        List<DocumentChunkDto> chunkDtos = new ArrayList<>();

        for (int i = 0; i < document.chunks().size(); i++) {

            TextSegment chunk = document.chunks().get(i);

            chunkDtos.add(
                    new DocumentChunkDto(
                            i,
                            chunk.text().length(),
                            chunk.text()
                    )
            );
        }

        return new DocumentChunksResponse(
                documentId,
                document.fileName(),
                chunkDtos.size(),
                chunkDtos
        );
    }

    // Retrieve extracted text for upcoming RAG stages
    public String getExtractedText(String documentId) {

        StoredDocument document =
                documents.get(documentId);

        if (document == null) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Document not found: " + documentId
            );
        }

        return document.extractedText();
    }

    private String getSafeFileName(String originalFileName) {

        if (originalFileName == null ||
                originalFileName.isBlank()) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Filename is required"
            );
        }

        // Remove any directory path supplied by the client
        String normalized = originalFileName.replace(
                '\\', '/'
        );

        return normalized.substring(
                normalized.lastIndexOf('/') + 1
        );
    }

    private boolean hasPdfSignature(byte[] bytes) {

        if (bytes.length < 5) {
            return false;
        }

        // PDF header normally starts within the first 1024 bytes
        int limit = Math.min(bytes.length - 4, 1024);

        for (int i = 0; i <= limit; i++) {

            if (bytes[i] == '%'
                    && bytes[i + 1] == 'P'
                    && bytes[i + 2] == 'D'
                    && bytes[i + 3] == 'F'
                    && bytes[i + 4] == '-') {

                return true;
            }
        }

        return false;
    }

    // Internal representation of an uploaded document
    private record StoredDocument(
            String fileName,
            int pageCount,
            String extractedText,
            List<TextSegment> chunks,
            List<float[]> embeddings
    ) {}
}
