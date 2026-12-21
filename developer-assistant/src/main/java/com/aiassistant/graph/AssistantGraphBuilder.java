package com.aiassistant.graph;

import org.bsc.langgraph4j.GraphStateException;
import org.bsc.langgraph4j.StateGraph;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static com.aiassistant.graph.NodeIds.*;
import static org.bsc.langgraph4j.StateGraph.END;
import static org.bsc.langgraph4j.StateGraph.START;
import static org.bsc.langgraph4j.action.AsyncEdgeAction.edge_async;
import static org.bsc.langgraph4j.action.AsyncNodeAction.node_async;

/**
 * The whole workflow in one place: which nodes exist and how they connect.
 *
 * <pre>
 * START -> intent -+-(RAG)----> retrieve -+-(empty)--> emptyRag -> END
 *                  |                      |
 *                  +-(other)-+------------+-(found)
 *                            v
 *                       loadMemory -+-(chat)----> supervisor <-> agents ----> compose -+
 *                                   +-(rag)-----> researcherAgent ---------------------+
 *                                   +-(tools)---> planTools -> [approvalGate] -> tools +
 *                                                                                      v
 *                                      save <-(ok)- validate -(bad)-> retry -> (back to the producer)
 *                                       ^               +-(give up)-> fallback ->------+
 *                                       +-> END
 * </pre>
 */
public final class AssistantGraphBuilder {

    private static final List<String> REQUIRED_NODES = List.of(
            INTENT, LOAD_MEMORY, RETRIEVE, EMPTY_RAG, PLAN_TOOLS, APPROVAL_GATE, TOOLS,
            SUPERVISOR, GENERAL_AGENT, TUTOR_AGENT, DEBUGGER_AGENT, REVIEWER_AGENT,
            RESEARCHER_AGENT, COMPOSE, VALIDATE, RETRY, FALLBACK, SAVE);

    private AssistantGraphBuilder() {
    }

    public static StateGraph<AssistantState> build(Collection<? extends GraphNode> nodes) {

        Map<String, GraphNode> byId = new LinkedHashMap<>();

        for (GraphNode node : nodes) {
            if (byId.put(node.id(), node) != null) {
                throw new IllegalStateException("Duplicate graph node: " + node.id());
            }
        }

        for (String id : REQUIRED_NODES) {
            if (!byId.containsKey(id)) {
                throw new IllegalStateException("Missing graph node: " + id);
            }
        }

        try {
            StateGraph<AssistantState> graph =
                    new StateGraph<>(AssistantState.SCHEMA, AssistantState::new);

            // Every node is a plain Java object wrapped as an async action
            for (GraphNode node : byId.values()) {
                graph.addNode(node.id(), node_async(node::apply));
            }

            graph.addEdge(START, INTENT);

            // Phase 2: conditional routing
            graph.addConditionalEdges(INTENT,
                    edge_async(AssistantRouting::afterIntent),
                    Map.of("RAG", RETRIEVE, "MEMORY", LOAD_MEMORY));

            graph.addConditionalEdges(RETRIEVE,
                    edge_async(AssistantRouting::afterRetrieve),
                    Map.of("EMPTY", EMPTY_RAG, "OK", LOAD_MEMORY));

            graph.addEdge(EMPTY_RAG, END);

            graph.addConditionalEdges(LOAD_MEMORY,
                    edge_async(AssistantRouting::afterMemory),
                    Map.of("RESEARCH", RESEARCHER_AGENT,
                            "TOOLS", PLAN_TOOLS,
                            "SUPERVISOR", SUPERVISOR));

            // Tool path with the optional human approval (Phase 4)
            graph.addConditionalEdges(PLAN_TOOLS,
                    edge_async(AssistantRouting::afterPlan),
                    Map.of("APPROVAL", APPROVAL_GATE, "RUN", TOOLS));

            graph.addConditionalEdges(APPROVAL_GATE,
                    edge_async(AssistantRouting::afterApproval),
                    Map.of("APPROVED", TOOLS,
                            "REJECTED", SUPERVISOR,
                            "REJECTED_RAG", RESEARCHER_AGENT));

            graph.addConditionalEdges(TOOLS,
                    edge_async(AssistantRouting::afterTools),
                    Map.of("OK", VALIDATE,
                            "FALLBACK", SUPERVISOR,
                            "FALLBACK_RAG", RESEARCHER_AGENT));

            // Multi-agent part (Phase 5): the supervisor loops over its agents
            graph.addConditionalEdges(SUPERVISOR,
                    edge_async(AssistantRouting::nextAgent),
                    Map.of("GENERAL", GENERAL_AGENT,
                            "TUTOR", TUTOR_AGENT,
                            "DEBUGGER", DEBUGGER_AGENT,
                            "REVIEWER", REVIEWER_AGENT,
                            "DONE", COMPOSE));

            graph.addEdge(GENERAL_AGENT, SUPERVISOR);
            graph.addEdge(TUTOR_AGENT, SUPERVISOR);
            graph.addEdge(DEBUGGER_AGENT, SUPERVISOR);
            graph.addEdge(REVIEWER_AGENT, SUPERVISOR);

            graph.addEdge(RESEARCHER_AGENT, VALIDATE);
            graph.addEdge(COMPOSE, VALIDATE);

            // Quality loop (Phase 4): validate, retry, give up
            graph.addConditionalEdges(VALIDATE,
                    edge_async(AssistantRouting::afterValidate),
                    Map.of("OK", SAVE, "RETRY", RETRY, "GIVE_UP", FALLBACK));

            graph.addConditionalEdges(RETRY,
                    edge_async(AssistantRouting::afterRetry),
                    Map.of("TOOLS", TOOLS,
                            "RESEARCHER", RESEARCHER_AGENT,
                            "SUPERVISOR", SUPERVISOR));

            graph.addEdge(FALLBACK, SAVE);
            graph.addEdge(SAVE, END);

            return graph;

        } catch (GraphStateException ex) {
            throw new IllegalStateException("The assistant graph is invalid", ex);
        }
    }
}