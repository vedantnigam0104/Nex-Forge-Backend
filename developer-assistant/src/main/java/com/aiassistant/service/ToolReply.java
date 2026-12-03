package com.aiassistant.service;

import com.aiassistant.dto.ToolCallDto;

import java.util.List;

/**
 * The final answer of a tool-assisted generation and the tools it called.
 */
public record ToolReply(
        String text,
        List<ToolCallDto> toolCalls
) {
}