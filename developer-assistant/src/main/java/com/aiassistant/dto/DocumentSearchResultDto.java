package com.aiassistant.dto;

public record DocumentSearchResultDto(
        String documentId,
        String fileName,
        int chunkIndex,
        String text,
        double similarityScore,
        Integer pageNumber
) {

    // Backward-compatible constructor
    public DocumentSearchResultDto(
            String documentId,
            String fileName,
            int chunkIndex,
            String text,
            double similarityScore) {

        this(
                documentId,
                fileName,
                chunkIndex,
                text,
                similarityScore,
                null
        );
    }
}