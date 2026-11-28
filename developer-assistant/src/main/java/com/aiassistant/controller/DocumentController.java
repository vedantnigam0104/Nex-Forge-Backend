
package com.aiassistant.controller;

import com.aiassistant.dto.DocumentChunksResponse;
import com.aiassistant.dto.DocumentUploadResponse;
import com.aiassistant.service.DocumentService;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import com.aiassistant.dto.DocumentSearchResultDto;
import com.aiassistant.service.InMemoryVectorStore;
import org.springframework.web.bind.annotation.RequestParam;
import java.util.List;
@RestController
@RequestMapping("/api/documents")
public class DocumentController {

    private final DocumentService documentService;

    private final InMemoryVectorStore vectorStore;

    public DocumentController(
            DocumentService documentService,
            InMemoryVectorStore vectorStore) {

        this.documentService = documentService;
        this.vectorStore = vectorStore;
    }

    @PostMapping(
            value = "/upload",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE
    )
    public DocumentUploadResponse uploadPdf(
            @RequestParam("file") MultipartFile file) {

        return documentService.uploadPdf(file);
    }

    @GetMapping("/{documentId}/chunks")
    public DocumentChunksResponse getDocumentChunks(
            @PathVariable String documentId) {

        return documentService.getDocumentChunks(documentId);
    }

    @GetMapping("/search")
    public List<DocumentSearchResultDto> searchDocuments(
            @RequestParam String query,
            @RequestParam(defaultValue = "5") int topK) {

        return vectorStore.search(query, topK);
    }
}
