package com.aiassistant.dto;

/**
 * The user's answer to a PENDING_APPROVAL response.
 */
public record ApprovalRequestDto(
        String threadId,
        Boolean approved
) {
}