
package com.aiassistant.service;

import com.aiassistant.dto.DocumentChunkDto;
import com.aiassistant.dto.DocumentChunksResponse;
import com.aiassistant.dto.DocumentUploadResponse;
import com.aiassistant.entity.DocumentEntity;
import com.aiassistant.repository.DocumentChunkRepository;
import com.aiassistant.repository.DocumentChunkRepository.ChunkTextView;
import com.aiassistant.repository.DocumentRepository;

import dev.langchain4j.data.segment.TextSegment;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
public class DocumentService {

    private static final long MAX_FILE_SIZE =
            10 * 1024 * 1024;

    private static final int PREVIEW_LENGTH = 1000;

    private static final int MAX_FILE_NAME_LENGTH = 255;

    private static final Logger log =
            LoggerFactory.getLogger(DocumentService.class);

    private final DocumentChunkingService documentChunkingService;

    private final EmbeddingService embeddingService;

    private final VectorStoreService vectorStore;

    private final DocumentRepository documentRepository;

    private final DocumentChunkRepository chunkRepository;

    public DocumentService(
            DocumentChunkingService documentChunkingService,
            EmbeddingService embeddingService,
            VectorStoreService vectorStore,
            DocumentRepository documentRepository,
            DocumentChunkRepository chunkRepository) {

        this.documentChunkingService = documentChunkingService;
        this.embeddingService = embeddingService;
        this.vectorStore = vectorStore;
        this.documentRepository = documentRepository;
        this.chunkRepository = chunkRepository;
    }

    /*
     * Upload PDF for the authenticated user.
     *
     * userId must come from the authenticated SecurityContext.
     */
    public DocumentUploadResponse uploadPdf(
            MultipartFile file,
            String userId) {

        validateUserId(userId);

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

        if (!fileName.toLowerCase(Locale.ROOT).endsWith(".pdf")) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Only PDF files are supported"
            );
        }

        if (fileName.length() > MAX_FILE_NAME_LENGTH) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "File name cannot be longer than "
                            + MAX_FILE_NAME_LENGTH + " characters"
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

            /*
             * Extract text page-by-page so chunks retain
             * their original PDF page numbers.
             */
            List<String> pageTexts = new ArrayList<>();

            StringBuilder fullText = new StringBuilder();

            int pageCount;

            try (PDDocument document = Loader.loadPDF(fileBytes)) {

                pageCount = document.getNumberOfPages();

                PDFTextStripper stripper = new PDFTextStripper();

                for (int pageNumber = 1;
                     pageNumber <= pageCount;
                     pageNumber++) {

                    stripper.setStartPage(pageNumber);
                    stripper.setEndPage(pageNumber);

                    String pageText = stripper.getText(document).trim();

                    pageTexts.add(pageText);

                    if (!pageText.isBlank()) {

                        if (!fullText.isEmpty()) {
                            fullText.append("\n\n");
                        }

                        fullText.append(pageText);
                    }
                }
            }

            String extractedText = fullText.toString();

            // Reject empty or scanned PDFs
            if (extractedText.isBlank()) {

                throw new ResponseStatusException(
                        HttpStatus.UNPROCESSABLE_ENTITY,
                        "No extractable text found. "
                                + "The PDF may contain scanned images. "
                                + "OCR support can be added later."
                );
            }

            // Generate a unique document ID
            String documentId = UUID.randomUUID().toString();

            // Split extracted PDF text into chunks
            List<TextSegment> chunks =
                    documentChunkingService.chunkDocument(
                            documentId,
                            fileName,
                            pageCount,
                            pageTexts
                    );

            if (chunks == null || chunks.isEmpty()) {

                throw new ResponseStatusException(
                        HttpStatus.UNPROCESSABLE_ENTITY,
                        "Unable to generate document chunks"
                );
            }

            // Generate embeddings for all chunks
            List<float[]> embeddings =
                    embeddingService.generateEmbeddings(chunks);

            if (embeddings == null || embeddings.size() != chunks.size()) {

                throw new ResponseStatusException(
                        HttpStatus.INTERNAL_SERVER_ERROR,
                        "Unable to generate embeddings for all document chunks"
                );
            }

            /*
             * Save document, chunks and embeddings.
             *
             * IMPORTANT:
             * userId is passed to VectorStoreService so the
             * document is associated with its authenticated owner.
             */
            vectorStore.saveDocument(
                    documentId,
                    userId,
                    fileName,
                    pageCount,
                    extractedText.length(),
                    chunks,
                    embeddings
            );

            log.info(
                    "Stored document {} for user {} ({}): {} chunks",
                    documentId,
                    userId,
                    fileName,
                    chunks.size()
            );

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

    /*
     * Retrieve document chunks.
     *
     * Only the authenticated document owner can access them.
     */
    public DocumentChunksResponse getDocumentChunks(
            String documentId,
            String userId) {

        validateUserId(userId);

        if (documentId == null || documentId.isBlank()) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Document ID cannot be empty"
            );
        }

        /*
         * Find the document using BOTH documentId and userId.
         *
         * If another user owns this document, return 404.
         */
        DocumentEntity document = documentRepository
                .findByIdAndOwner_Id(documentId, userId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Document not found"
                ));

        /*
         * Retrieve chunks only from the authenticated user's
         * document.
         */
        List<ChunkTextView> chunks =
                chunkRepository
                        .findByDocument_IdAndDocument_Owner_IdOrderByChunkIndexAsc(
                                documentId,
                                userId
                        );

        List<DocumentChunkDto> chunkDtos = new ArrayList<>();

        for (ChunkTextView chunk : chunks) {

            String content = chunk.getContent();

            chunkDtos.add(
                    new DocumentChunkDto(
                            chunk.getChunkIndex(),
                            chunk.getPageNumber(),
                            content.length(),
                            content,
                            chunk.getStartSeconds(),
                            chunk.getEndSeconds()
                    )
            );
        }

        return new DocumentChunksResponse(
                documentId,
                document.getFileName(),
                chunkDtos.size(),
                chunkDtos
        );
    }

    /*
     * Validate authenticated user.
     */
    private void validateUserId(String userId) {

        if (userId == null || userId.isBlank()) {

            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "Authenticated user is required"
            );
        }
    }

    /*
     * Remove directory paths supplied by the client.
     */
    private String getSafeFileName(String originalFileName) {

        if (originalFileName == null ||
                originalFileName.isBlank()) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Filename is required"
            );
        }

        String normalized = originalFileName.replace(
                '\\',
                '/'
        );

        return normalized.substring(
                normalized.lastIndexOf('/') + 1
        );
    }

    /*
     * Validate actual PDF signature.
     */
    private boolean hasPdfSignature(byte[] bytes) {

        if (bytes.length < 5) {
            return false;
        }

        // PDF header normally starts within the first 1024 bytes
        int limit = Math.min(bytes.length - 5, 1024);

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
}
