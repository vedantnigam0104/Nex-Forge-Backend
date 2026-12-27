package com.aiassistant.dto;

public record AudioUploadResponse(

        String documentId,

        String fileName,

        /* Always PROCESSING right after the upload is accepted. */
        String status,

        String message

) {
}