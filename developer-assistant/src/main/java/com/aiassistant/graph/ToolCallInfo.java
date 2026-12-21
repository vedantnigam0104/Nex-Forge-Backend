package com.aiassistant.graph;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A tool call used by the graph nodes. Stored in the state as a plain Map.
 */
public record ToolCallInfo(String name, String arguments) {

    Map<String, String> toState() {
        Map<String, String> map = new LinkedHashMap<>();
        map.put("name", name);
        map.put("arguments", arguments);
        return map;
    }

    static ToolCallInfo fromState(Map<String, String> map) {
        return new ToolCallInfo(map.get("name"), map.get("arguments"));
    }
}