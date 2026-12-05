package com.aiassistant.controller;

import com.aiassistant.auth.CurrentUser;
import com.aiassistant.dto.DocumentChunksResponse;
import com.aiassistant.dto.DocumentSearchResultDto;
import com.aiassistant.dto.DocumentUploadResponse;
import com.aiassistant.service.DocumentService;
import com.aiassistant.service.VectorStoreService;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/api/documents")
public class DocumentController {

    private final DocumentService documentService;

    private final VectorStoreService vectorStore;

    private final CurrentUser currentUser;

    public DocumentController(
            DocumentService documentService,
            VectorStoreService vectorStore, CurrentUser currentUser) {

        this.documentService = documentService;
        this.vectorStore = vectorStore;
        this.currentUser = currentUser;
    }

    @PostMapping(
            value = "/upload",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE
    )
    public DocumentUploadResponse uploadPdf(
            @RequestParam("file") MultipartFile file) {

        return documentService.uploadPdf(
                file,
                currentUser.id()
        );
    }

    @GetMapping("/{documentId}/chunks")
    public DocumentChunksResponse getDocumentChunks(
            @PathVariable String documentId) {

        return documentService.getDocumentChunks(
                documentId,
                currentUser.id()
        );
    }

    @GetMapping("/search")
    public List<DocumentSearchResultDto> searchDocuments(
            @RequestParam String query,
            @RequestParam(defaultValue = "5") int topK) {

        return vectorStore.search(
                query,
                topK,
                null,
                currentUser.id()
        );
    }
}