
package com.aiassistant.dto;

import java.util.List;

public record ChatRequestDto(

        String chatId,

        String message,

        String role,

        String programmingLanguage,

        String experienceLevel,

        String responseStyle,

        // null means memory is enabled by default
        Boolean memoryEnabled,

        // Used to restore conversation history
        List<HistoryMessageDto> history,

        // null or false means normal chat
        Boolean useRag,

        // PDFs attached to this chat. null or empty searches all documents.
        // PDFs attached to this chat. null or empty searches all documents.
        List<String> documentIds,

        // null means tools are enabled. false answers without any tool.
        Boolean useTools,

        // true: pause before tools run and wait for POST /api/chat/approve
        Boolean requireApproval

) {
}
