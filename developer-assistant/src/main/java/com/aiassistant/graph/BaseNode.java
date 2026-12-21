package com.aiassistant.graph;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Base class that records every visited node in the state's "path", so a
 * response can show how the graph got to its answer.
 */
public abstract class BaseNode implements GraphNode {

    /** Puts the changes of this node into {@code out}. */
    protected abstract void run(AssistantState state, Map<String, Object> out) throws Exception;

    @Override
    public final Map<String, Object> apply(AssistantState state) throws Exception {

        Map<String, Object> out = new HashMap<>();

        run(state, out);

        // Records become Maps: the state holds JDK types only
        AssistantState.normalize(out);

        List<String> path = new ArrayList<>(state.path());
        path.add(id());
        out.put(AssistantState.PATH, path);

        return out;
    }
}