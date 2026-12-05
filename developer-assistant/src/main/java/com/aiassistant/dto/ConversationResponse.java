package com.aiassistant.dto;

import java.time.Instant;

public record ConversationResponse(
        String id,
        Instant createdAt,
        Instant updatedAt
) {}