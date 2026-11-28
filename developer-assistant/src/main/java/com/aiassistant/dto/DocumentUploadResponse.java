package com.aiassistant.dto;

public record DocumentUploadResponse(

        String documentId,

        String fileName,

        int pageCount,

        int characterCount,

        String textPreview,

        String message

) {
}