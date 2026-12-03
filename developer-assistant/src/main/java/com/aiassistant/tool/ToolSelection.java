package com.aiassistant.tool;

import java.util.List;

/**
 * The tool groups offered to the model for one request.
 */
public record ToolSelection(List<ToolGroup> groups) {

    public static ToolSelection none() {
        return new ToolSelection(List.of());
    }

    public boolean hasTools() {
        return !groups.isEmpty();
    }
}