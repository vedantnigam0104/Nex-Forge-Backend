package com.aiassistant.graph;

/**
 * Names of the graph nodes. Edges refer to these constants so a typo is a
 * compile error instead of a runtime error.
 */
public final class NodeIds {

    public static final String INTENT = "intent";
    public static final String LOAD_MEMORY = "loadMemory";
    public static final String RETRIEVE = "retrieve";
    public static final String EMPTY_RAG = "emptyRag";
    public static final String PLAN_TOOLS = "planTools";
    public static final String APPROVAL_GATE = "approvalGate";
    public static final String TOOLS = "tools";
    public static final String SUPERVISOR = "supervisor";
    public static final String GENERAL_AGENT = "generalAgent";
    public static final String TUTOR_AGENT = "tutorAgent";
    public static final String DEBUGGER_AGENT = "debuggerAgent";
    public static final String REVIEWER_AGENT = "reviewerAgent";
    public static final String RESEARCHER_AGENT = "researcherAgent";
    public static final String COMPOSE = "compose";
    public static final String VALIDATE = "validate";
    public static final String RETRY = "retry";
    public static final String FALLBACK = "fallback";
    public static final String SAVE = "save";

    private NodeIds() {
    }
}