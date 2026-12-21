package com.aiassistant.graph.demo;

import org.bsc.langgraph4j.CompiledGraph;
import org.bsc.langgraph4j.GraphStateException;
import org.bsc.langgraph4j.StateGraph;
import org.bsc.langgraph4j.state.AgentState;
import org.bsc.langgraph4j.state.Channel;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.bsc.langgraph4j.StateGraph.END;
import static org.bsc.langgraph4j.StateGraph.START;
import static org.bsc.langgraph4j.action.AsyncNodeAction.node_async;

/**
 * Phase 1: the smallest useful LangGraph4j program.
 *
 * - a STATE is a map of values (here: "text" and "steps")
 * - a NODE reads the state and returns the values it wants to change
 * - an EDGE says which node runs next
 * - compile() turns the description into something you can run
 *
 *   START -> greet -> shout -> END
 *
 * You can delete this class when you understand it; nothing else uses it.
 */
@Component
public class HelloGraph {

    public static class DemoState extends AgentState {

        public static final Map<String, Channel<?>> SCHEMA = Map.of();

        public DemoState(Map<String, Object> initData) {
            super(initData);
        }

        public String text() {
            Object value = data().get("text");
            return value == null ? "" : value.toString();
        }

        @SuppressWarnings("unchecked")
        public List<String> steps() {
            Object value = data().get("steps");
            return value instanceof List<?> list ? (List<String>) list : List.of();
        }
    }

    private final CompiledGraph<DemoState> graph;

    public HelloGraph() {

        try {
            StateGraph<DemoState> workflow =
                    new StateGraph<>(DemoState.SCHEMA, DemoState::new);

            // Node 1: add a greeting
            workflow.addNode("greet", node_async(state -> {
                List<String> steps = new ArrayList<>(state.steps());
                steps.add("greet");
                return Map.of("text", "Hello, " + state.text(), "steps", steps);
            }));

            // Node 2: make it loud
            workflow.addNode("shout", node_async(state -> {
                List<String> steps = new ArrayList<>(state.steps());
                steps.add("shout");
                return Map.of("text", state.text().toUpperCase() + "!", "steps", steps);
            }));

            // Edges: START -> greet -> shout -> END
            workflow.addEdge(START, "greet");
            workflow.addEdge("greet", "shout");
            workflow.addEdge("shout", END);

            this.graph = workflow.compile();

        } catch (GraphStateException ex) {
            throw new IllegalStateException("The demo graph is invalid", ex);
        }
    }

    public Map<String, Object> run(String text) {

        DemoState result = graph.invoke(Map.of("text", text))
                .orElseThrow(() -> new IllegalStateException("The demo graph returned no state"));

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("result", result.text());
        response.put("steps", result.steps());

        return response;
    }
}