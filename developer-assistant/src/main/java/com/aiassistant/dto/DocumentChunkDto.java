package com.aiassistant.dto;

public record DocumentChunkDto(
        int chunkIndex,
        Integer pageNumber,
        int characterCount,
        String text
) {
}