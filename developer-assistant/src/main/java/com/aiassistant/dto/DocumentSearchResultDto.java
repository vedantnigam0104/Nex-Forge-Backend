package com.aiassistant.dto;

public record DocumentSearchResultDto(
        String documentId,
        String fileName,
        int chunkIndex,
        String text,
        double similarityScore,
        Integer pageNumber,
        // Audio only (null for PDFs): position in the recording, in seconds
        Double startSeconds,
        Double endSeconds
) {

    // Backward-compatible constructor (PDF results)
    public DocumentSearchResultDto(
            String documentId,
            String fileName,
            int chunkIndex,
            String text,
            double similarityScore,
            Integer pageNumber) {

        this(
                documentId,
                fileName,
                chunkIndex,
                text,
                similarityScore,
                pageNumber,
                null,
                null
        );
    }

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
                null,
                null,
                null
        );
    }
}