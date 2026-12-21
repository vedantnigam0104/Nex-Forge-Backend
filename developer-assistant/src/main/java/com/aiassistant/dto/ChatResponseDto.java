package com.aiassistant.dto;

import java.util.List;

public record ChatResponseDto(
        String chatId,
        String response,

        // Tools the assistant called while answering (empty if none)
        List<ToolCallDto> toolCalls,

        // COMPLETED, or PENDING_APPROVAL while a human decision is needed
        String status,

        // Only set while PENDING_APPROVAL: send it to POST /api/chat/approve
        String threadId,

        // Which agent answered, for example TUTOR, DEBUGGER+REVIEWER, TOOLS
        String agent,

        // How the request was classified: CHAT, TOOL or RAG
        String route,

        // The graph nodes that ran, in order
        List<String> trace
) {

    public ChatResponseDto(String chatId, String response, List<ToolCallDto> toolCalls) {
        this(chatId, response, toolCalls, "COMPLETED", null, null, null, List.of());
    }

    public ChatResponseDto(String chatId, String response) {
        this(chatId, response, List.of());
    }
}