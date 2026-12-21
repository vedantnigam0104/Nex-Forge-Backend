package com.aiassistant.graph;

import java.util.Map;

/**
 * A step of the assistant graph.
 */
public interface GraphNode {

    /** The node name used in the graph (see {@link NodeIds}). */
    String id();

    /** Reads the state and returns the keys it wants to change. */
    Map<String, Object> apply(AssistantState state) throws Exception;
}