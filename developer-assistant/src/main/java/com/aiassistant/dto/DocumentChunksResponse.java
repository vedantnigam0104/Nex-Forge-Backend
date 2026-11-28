package com.aiassistant.dto;

import java.util.List;

public record DocumentChunksResponse(

        String documentId,

        String fileName,

        int totalChunks,

        List<DocumentChunkDto> chunks

) {
}