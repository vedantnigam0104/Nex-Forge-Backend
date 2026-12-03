package com.aiassistant.dto;

/**
 * A tool the assistant called while answering, with its JSON arguments.
 */
public record ToolCallDto(
        String name,
        String arguments
) {
}