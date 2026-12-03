package com.aiassistant.dto;

/**
 * Describes one tool the assistant can use (returned by GET /api/tools).
 */
public record ToolInfoDto(
        String name,
        String description,
        String group
) {
}