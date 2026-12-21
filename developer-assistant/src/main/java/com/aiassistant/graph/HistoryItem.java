package com.aiassistant.graph;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * One chat message used by the graph nodes.
 *
 * Inside the graph state it is stored as a plain Map (see {@link #toState()}),
 * never as this class: the state must hold JDK types only.
 *
 * @param role    "user" or "assistant"
 * @param content message text
 */
public record HistoryItem(String role, String content) {

    Map<String, String> toState() {
        Map<String, String> map = new LinkedHashMap<>();
        map.put("role", role);
        map.put("content", content);
        return map;
    }

    static HistoryItem fromState(Map<String, String> map) {
        return new HistoryItem(map.get("role"), map.get("content"));
    }
}