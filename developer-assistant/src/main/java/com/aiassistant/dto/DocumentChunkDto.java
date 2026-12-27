package com.aiassistant.dto;

public record DocumentChunkDto(
        int chunkIndex,
        Integer pageNumber,
        int characterCount,
        String text,
        // Audio only (null for PDFs): position in the recording, in seconds
        Double startSeconds,
        Double endSeconds
) {

    // Backward-compatible constructor (PDF chunks)
    public DocumentChunkDto(
            int chunkIndex,
            Integer pageNumber,
            int characterCount,
            String text) {

        this(chunkIndex, pageNumber, characterCount, text, null, null);
    }
}