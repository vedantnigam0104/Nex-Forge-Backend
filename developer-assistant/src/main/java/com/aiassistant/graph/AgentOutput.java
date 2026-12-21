package com.aiassistant.graph;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The answer of one specialist agent, before the supervisor combines them.
 * Stored in the state as a plain Map.
 */
public record AgentOutput(String agent, String text) {

    Map<String, String> toState() {
        Map<String, String> map = new LinkedHashMap<>();
        map.put("agent", agent);
        map.put("text", text);
        return map;
    }

    static AgentOutput fromState(Map<String, String> map) {
        return new AgentOutput(map.get("agent"), map.get("text"));
    }
}