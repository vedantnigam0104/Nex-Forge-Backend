package com.aiassistant.graph;

/**
 * The decisions behind the conditional edges. Each method reads the state
 * and returns a label; the graph builder maps labels to nodes. They are
 * plain functions, so they are easy to test without running a graph.
 */
public final class AssistantRouting {

    public static final String ROUTE_CHAT = "CHAT";
    public static final String ROUTE_TOOL = "TOOL";
    public static final String ROUTE_RAG = "RAG";

    private AssistantRouting() {
    }

    /** RAG questions retrieve first; everything else loads memory. */
    public static String afterIntent(AssistantState state) {
        return ROUTE_RAG.equals(state.route()) ? "RAG" : "MEMORY";
    }

    public static String afterRetrieve(AssistantState state) {
        return state.ragContext().isBlank() ? "EMPTY" : "OK";
    }

    /** Which kind of answer is generated, once memory is loaded. */
    public static String afterMemory(AssistantState state) {

        if (ROUTE_RAG.equals(state.route())) {
            // PDF question that also needs a tool, otherwise the research agent
            return state.toolGroups().isEmpty() ? "RESEARCH" : "TOOLS";
        }

        return ROUTE_TOOL.equals(state.route()) ? "TOOLS" : "SUPERVISOR";
    }

    /** Pause for a human only in a run that has a thread (checkpoints). */
    public static String afterPlan(AssistantState state) {
        return state.requireApproval() && state.threadId() != null ? "APPROVAL" : "RUN";
    }

    public static String afterApproval(AssistantState state) {

        if (state.approved()) {
            return "APPROVED";
        }

        return state.useRag() ? "REJECTED_RAG" : "REJECTED";
    }

    public static String afterTools(AssistantState state) {

        if (state.toolFallback()) {
            return state.useRag() ? "FALLBACK_RAG" : "FALLBACK";
        }

        return "OK";
    }

    /** The supervisor names the next agent, or DONE. */
    public static String nextAgent(AssistantState state) {

        return switch (state.nextAgent()) {
            case "TUTOR" -> "TUTOR";
            case "DEBUGGER" -> "DEBUGGER";
            case "REVIEWER" -> "REVIEWER";
            case "GENERAL" -> "GENERAL";
            default -> "DONE";
        };
    }

    public static String afterValidate(AssistantState state) {

        if (state.valid()) {
            return "OK";
        }

        return state.attempts() < state.maxRetries() ? "RETRY" : "GIVE_UP";
    }

    /** A retry goes back to the node that produced the rejected answer. */
    public static String afterRetry(AssistantState state) {

        return switch (state.producer()) {
            case NodeIds.TOOLS -> "TOOLS";
            case NodeIds.RESEARCHER_AGENT -> "RESEARCHER";
            default -> "SUPERVISOR";
        };
    }
}