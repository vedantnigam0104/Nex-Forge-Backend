package com.aiassistant.dto;

public record DocumentChunkDto(

        int chunkIndex,

        int characterCount,

        String text

) {
}