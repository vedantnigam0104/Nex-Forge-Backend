package com.aiassistant.dto;

/**
 * A single earlier message of a conversation, sent by the client so the
 * backend can restore context after a restart or a regenerate.
 *
 * @param role    "user" or "assistant"
 * @param content message text
 */
public record HistoryMessageDto(
        String role,
        String content
) {
}
