package com.aiassistant.dto;

public record DocumentSearchResultDto(
        String documentId,
        String fileName,
        int chunkIndex,
        String text,
        double similarityScore
) {}