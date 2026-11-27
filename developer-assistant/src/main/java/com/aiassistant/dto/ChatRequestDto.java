package com.aiassistant.dto;

import java.util.List;

public record ChatRequestDto(

        String chatId,

        String message,

        String role,

        String programmingLanguage,

        String experienceLevel,

        String responseStyle,

        // null means "memory on" (default behaviour)
        Boolean memoryEnabled,

        // Earlier messages of this conversation. Only used to seed the
        // server-side memory when it is empty (e.g. after a restart).
        List<HistoryMessageDto> history

) {
}
