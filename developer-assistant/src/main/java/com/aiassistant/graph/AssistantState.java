package com.aiassistant.graph;

import org.bsc.langgraph4j.state.AgentState;
import org.bsc.langgraph4j.state.Channel;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * The data that flows through the assistant graph.
 *
 * A LangGraph4j state is a map. Every node reads it and returns a map with
 * only the keys it wants to change (a later value replaces an earlier one).
 * The state may contain JDK types ONLY (String, numbers, Boolean, List, Map).
 * LangGraph4j copies the state by serialization; an application class in it
 * fails under Spring Boot DevTools, which loads your classes in a second
 * classloader ("X cannot be cast to X"). Messages, tool calls and agent
 * outputs are therefore stored as Maps and turned into records on read.
 */
public class AssistantState extends AgentState {

    /** No special merge rules: a new value simply replaces the old one. */
    public static final Map<String, Channel<?>> SCHEMA = Map.of();

    // ---- request
    public static final String USER_ID = "userId";
    public static final String CHAT_ID = "chatId";
    public static final String MESSAGE = "message";
    public static final String ROLE = "role";
    public static final String LANGUAGE = "programmingLanguage";
    public static final String LEVEL = "experienceLevel";
    public static final String STYLE = "responseStyle";
    public static final String MEMORY_ENABLED = "memoryEnabled";
    public static final String USE_RAG = "useRag";
    public static final String DOCUMENT_IDS = "documentIds";
    public static final String USE_TOOLS = "useTools";
    public static final String REQUIRE_APPROVAL = "requireApproval";
    public static final String HISTORY = "history";
    public static final String THREAD_ID = "threadId";

    // ---- routing
    public static final String ROUTE = "route";
    public static final String TOOL_GROUPS = "toolGroups";
    public static final String MAX_RETRIES = "maxRetries";
    public static final String PLAN_BUILT = "planBuilt";
    public static final String PLAN = "plan";
    public static final String NEXT_AGENT = "nextAgent";
    public static final String AGENT_OUTPUTS = "agentOutputs";
    public static final String AGENT = "agent";
    public static final String PRODUCER = "producer";

    // ---- context
    public static final String EPOCH = "epoch";
    public static final String MEMORY = "memory";
    public static final String HAS_HISTORY = "hasHistory";
    public static final String RAG_CONTEXT = "ragContext";
    public static final String RAG_MODE = "ragMode";

    // ---- output
    public static final String REPLY = "reply";
    public static final String TOOL_CALLS = "toolCalls";
    public static final String STATUS = "status";
    public static final String PENDING_MESSAGE = "pendingMessage";
    public static final String SAVE_REPLY = "saveReply";

    // ---- quality loop
    public static final String ATTEMPTS = "attempts";
    public static final String FEEDBACK = "feedback";
    public static final String VALID = "valid";
    public static final String ISSUE = "issue";
    public static final String TOOL_FALLBACK = "toolFallback";
    public static final String APPROVED = "approved";

    // ---- trace
    public static final String PATH = "path";

    public static final String STATUS_COMPLETED = "COMPLETED";
    public static final String STATUS_PENDING_APPROVAL = "PENDING_APPROVAL";

    public AssistantState(Map<String, Object> initData) {
        super(initData);
    }

    // ------------------------------------------------------------ input

    /** Builds the input map for a new run. Null values are left out. */
    public static Map<String, Object> input(
            String userId,
            String chatId,
            String message,
            String role,
            String programmingLanguage,
            String experienceLevel,
            String responseStyle,
            boolean memoryEnabled,
            List<HistoryItem> history,
            boolean useRag,
            List<String> documentIds,
            boolean useTools,
            boolean requireApproval,
            String threadId) {

        Map<String, Object> data = new HashMap<>();

        put(data, USER_ID, userId);
        put(data, CHAT_ID, chatId);
        put(data, MESSAGE, message);
        put(data, ROLE, role);
        put(data, LANGUAGE, programmingLanguage);
        put(data, LEVEL, experienceLevel);
        put(data, STYLE, responseStyle);
        data.put(MEMORY_ENABLED, memoryEnabled);
        data.put(HISTORY, toState(history == null ? List.of() : history));
        data.put(USE_RAG, useRag);
        data.put(DOCUMENT_IDS, documentIds == null ? new ArrayList<String>() : new ArrayList<>(documentIds));
        data.put(USE_TOOLS, useTools);
        data.put(REQUIRE_APPROVAL, requireApproval);
        put(data, THREAD_ID, threadId);

        return data;
    }

    private static void put(Map<String, Object> data, String key, String value) {
        if (value != null) {
            data.put(key, value);
        }
    }

    // --------------------------------------------------------- accessors

    public String userId() {
        return text(USER_ID);
    }

    public String chatId() {
        return text(CHAT_ID);
    }

    public String message() {
        return text(MESSAGE);
    }

    /** The assistant mode chosen by the user, or null. */
    public String role() {
        String role = text(ROLE);
        return role.isBlank() ? null : role;
    }

    public String programmingLanguage() {
        String value = text(LANGUAGE);
        return value.isBlank() ? null : value;
    }

    public String experienceLevel() {
        String value = text(LEVEL);
        return value.isBlank() ? null : value;
    }

    public String responseStyle() {
        String value = text(STYLE);
        return value.isBlank() ? null : value;
    }

    public boolean memoryEnabled() {
        return flag(MEMORY_ENABLED, true);
    }

    public boolean useRag() {
        return flag(USE_RAG, false);
    }

    public boolean useTools() {
        return flag(USE_TOOLS, true);
    }

    public boolean requireApproval() {
        return flag(REQUIRE_APPROVAL, false);
    }

    public List<String> documentIds() {
        return list(DOCUMENT_IDS);
    }

    public List<HistoryItem> history() {
        return records(HISTORY, HistoryItem::fromState);
    }

    public String threadId() {
        String value = text(THREAD_ID);
        return value.isBlank() ? null : value;
    }

    public String route() {
        return text(ROUTE);
    }

    public List<String> toolGroups() {
        return list(TOOL_GROUPS);
    }

    public int maxRetries() {
        return number(MAX_RETRIES, 1);
    }

    public boolean planBuilt() {
        return flag(PLAN_BUILT, false);
    }

    public List<String> plan() {
        return list(PLAN);
    }

    public String nextAgent() {
        return text(NEXT_AGENT);
    }

    public List<AgentOutput> agentOutputs() {
        return records(AGENT_OUTPUTS, AgentOutput::fromState);
    }

    public String agent() {
        return text(AGENT);
    }

    public String producer() {
        return text(PRODUCER);
    }

    public long epoch() {
        Object value = data().get(EPOCH);
        return value instanceof Number number ? number.longValue() : 0L;
    }

    public List<HistoryItem> memory() {
        return records(MEMORY, HistoryItem::fromState);
    }

    public boolean hasHistory() {
        return flag(HAS_HISTORY, false);
    }

    public String ragContext() {
        return text(RAG_CONTEXT);
    }

    public String ragMode() {
        return text(RAG_MODE);
    }

    public String reply() {
        return text(REPLY);
    }

    public List<ToolCallInfo> toolCalls() {
        return records(TOOL_CALLS, ToolCallInfo::fromState);
    }

    public String status() {
        return text(STATUS);
    }

    public String pendingMessage() {
        return text(PENDING_MESSAGE);
    }

    public boolean saveReply() {
        return flag(SAVE_REPLY, true);
    }

    public int attempts() {
        return number(ATTEMPTS, 0);
    }

    public String feedback() {
        return text(FEEDBACK);
    }

    public boolean valid() {
        return flag(VALID, false);
    }

    public String issue() {
        return text(ISSUE);
    }

    public boolean toolFallback() {
        return flag(TOOL_FALLBACK, false);
    }

    public boolean approved() {
        return flag(APPROVED, false);
    }

    public List<String> path() {
        return list(PATH);
    }

    // ----------------------------------------------------------- helpers

    private String text(String key) {
        Object value = data().get(key);
        return value == null ? "" : value.toString();
    }

    private boolean flag(String key, boolean defaultValue) {
        Object value = data().get(key);
        return value instanceof Boolean flag ? flag : defaultValue;
    }

    private int number(String key, int defaultValue) {
        Object value = data().get(key);
        return value instanceof Number number ? number.intValue() : defaultValue;
    }

    /** Reads a list of Maps from the state and turns each Map into a record. */
    @SuppressWarnings("unchecked")
    private <T> List<T> records(String key, Function<Map<String, String>, T> mapper) {

        Object value = data().get(key);

        List<T> result = new ArrayList<>();

        if (value instanceof List<?> list) {
            for (Object element : list) {
                result.add(mapper.apply((Map<String, String>) element));
            }
        }

        return result;
    }

    /**
     * Turns the records a node put into its result into Maps, so the state
     * keeps holding JDK types only. Called for every node result.
     */
    static void normalize(Map<String, Object> changes) {

        for (String key : List.of(HISTORY, MEMORY, TOOL_CALLS, AGENT_OUTPUTS)) {

            Object value = changes.get(key);

            if (value instanceof List<?> list) {
                changes.put(key, toState(list));
            }
        }
    }

    private static List<Map<String, String>> toState(List<?> elements) {

        List<Map<String, String>> maps = new ArrayList<>();

        for (Object element : elements) {

            if (element instanceof HistoryItem item) {
                maps.add(item.toState());
            } else if (element instanceof ToolCallInfo call) {
                maps.add(call.toState());
            } else if (element instanceof AgentOutput output) {
                maps.add(output.toState());
            } else {
                @SuppressWarnings("unchecked")
                Map<String, String> map = (Map<String, String>) element;
                maps.add(map);
            }
        }

        return maps;
    }

    @SuppressWarnings("unchecked")
    private <T> List<T> list(String key) {
        Object value = data().get(key);
        return value instanceof List<?> list ? (List<T>) list : List.of();
    }
}