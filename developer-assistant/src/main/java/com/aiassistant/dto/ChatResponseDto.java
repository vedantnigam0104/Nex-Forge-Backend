package com.aiassistant.dto;

import java.util.List;

public record ChatResponseDto(
        String chatId,
        String response,

        // Tools the assistant called while answering (empty if none)
        List<ToolCallDto> toolCalls
) {

    public ChatResponseDto(String chatId, String response) {
        this(chatId, response, List.of());
    }
}