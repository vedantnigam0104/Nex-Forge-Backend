package com.aiassistant.graph;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import static com.aiassistant.graph.AssistantState.*;
import static com.aiassistant.graph.NodeIds.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Runs the REAL graph (AssistantGraphBuilder + GraphRunner on the real
 * LangGraph4j engine) with fake nodes. It proves the wiring: which node runs
 * after which, the retry cycle, the approval pause and resume, and that the
 * state only holds JDK types. It needs no Ollama, database or Spring context.
 */
class AssistantGraphWiringTest {

    private static final List<String> ALL_NODES = List.of(
            INTENT, LOAD_MEMORY, RETRIEVE, EMPTY_RAG, PLAN_TOOLS, APPROVAL_GATE, TOOLS,
            SUPERVISOR, GENERAL_AGENT, TUTOR_AGENT, DEBUGGER_AGENT, REVIEWER_AGENT,
            RESEARCHER_AGENT, COMPOSE, VALIDATE, RETRY, FALLBACK, SAVE);

    // ------------------------------------------------------------ helpers

    private static GraphNode node(String id, Function<AssistantState, Map<String, Object>> action) {
        return new BaseNode() {
            @Override
            public String id() {
                return id;
            }

            @Override
            protected void run(AssistantState state, Map<String, Object> out) {
                out.putAll(action.apply(state));
            }
        };
    }

    /** Every node exists and does nothing; tests then replace the ones they need. */
    private static Map<String, GraphNode> nodes() {

        Map<String, GraphNode> nodes = new LinkedHashMap<>();

        for (String id : ALL_NODES) {
            nodes.put(id, node(id, state -> Map.of()));
        }

        return nodes;
    }

    private static void set(Map<String, GraphNode> nodes, String id,
                            Function<AssistantState, Map<String, Object>> action) {
        nodes.put(id, node(id, action));
    }

    /** intent -> loadMemory -> supervisor -> generalAgent -> supervisor -> compose -> validate -> save */
    private static Map<String, GraphNode> chatNodes() {

        Map<String, GraphNode> nodes = nodes();

        set(nodes, INTENT, s -> Map.of(ROUTE, "CHAT", TOOL_GROUPS, new ArrayList<String>(), MAX_RETRIES, 1));

        set(nodes, SUPERVISOR, s -> s.planBuilt()
                ? Map.of(NEXT_AGENT, "DONE")
                : Map.of(PLAN_BUILT, true, PLAN, new ArrayList<String>(), NEXT_AGENT, "GENERAL",
                AGENT_OUTPUTS, new ArrayList<AgentOutput>()));

        set(nodes, GENERAL_AGENT, s -> {
            List<AgentOutput> outputs = new ArrayList<>(s.agentOutputs());
            outputs.add(new AgentOutput("GENERAL", "hello"));
            return Map.of(AGENT_OUTPUTS, outputs);
        });

        set(nodes, COMPOSE, s -> Map.of(
                REPLY, s.agentOutputs().get(0).text(), AGENT, "GENERAL", PRODUCER, COMPOSE));

        set(nodes, VALIDATE, s -> Map.of(VALID, true));
        set(nodes, SAVE, s -> Map.of(STATUS, STATUS_COMPLETED));

        return nodes;
    }

    private static GraphRunner runner(Map<String, GraphNode> nodes) {
        return new GraphRunner(new ArrayList<>(nodes.values()));
    }

    private static Map<String, Object> input(boolean useRag, boolean requireApproval, String threadId) {
        return AssistantState.input("u1", "c1", "hi", null, null, null, null, true,
                List.of(), useRag, List.of(), true, requireApproval, threadId);
    }

    private static void assertJdkTypesOnly(Object value, String path) {

        if (value == null) {
            return;
        }

        if (value instanceof Map<?, ?> map) {
            map.forEach((key, element) -> assertJdkTypesOnly(element, path + "." + key));
            return;
        }

        if (value instanceof Collection<?> collection) {
            int index = 0;
            for (Object element : collection) {
                assertJdkTypesOnly(element, path + "[" + index++ + "]");
            }
            return;
        }

        assertTrue(value.getClass().getName().startsWith("java."),
                path + " holds " + value.getClass().getName()
                        + ": the state must contain JDK types only (breaks under Spring DevTools)");
    }

    // ------------------------------------------------------------ routing

    @Test
    void chatRequestFollowsTheSupervisorLoop() {

        AssistantState result = runner(chatNodes()).run(input(false, false, null));

        assertEquals(List.of("intent", "loadMemory", "supervisor", "generalAgent",
                "supervisor", "compose", "validate", "save"), result.path());
        assertEquals("hello", result.reply());
        assertEquals(STATUS_COMPLETED, result.status());
    }

    @Test
    void documentQuestionWithoutExcerptsStopsEarly() {

        Map<String, GraphNode> nodes = chatNodes();
        set(nodes, INTENT, s -> Map.of(ROUTE, "RAG", TOOL_GROUPS, new ArrayList<String>(), MAX_RETRIES, 1));
        set(nodes, RETRIEVE, s -> Map.of(RAG_CONTEXT, ""));
        set(nodes, EMPTY_RAG, s -> Map.of(REPLY, "nothing found", STATUS, STATUS_COMPLETED));

        AssistantState result = runner(nodes).run(input(true, false, null));

        assertEquals(List.of("intent", "retrieve", "emptyRag"), result.path());
        assertEquals("nothing found", result.reply());
    }

    @Test
    void documentQuestionWithExcerptsReachesTheResearcher() {

        Map<String, GraphNode> nodes = chatNodes();
        set(nodes, INTENT, s -> Map.of(ROUTE, "RAG", TOOL_GROUPS, new ArrayList<String>(), MAX_RETRIES, 1));
        set(nodes, RETRIEVE, s -> Map.of(RAG_CONTEXT, "some excerpt"));
        set(nodes, RESEARCHER_AGENT, s -> Map.of(REPLY, "answer", AGENT, "RESEARCHER", PRODUCER, RESEARCHER_AGENT));

        AssistantState result = runner(nodes).run(input(true, false, null));

        assertEquals(List.of("intent", "retrieve", "loadMemory", "researcherAgent", "validate", "save"),
                result.path());
    }

    @Test
    void toolQuestionRunsThePlanAndToolNodes() {

        Map<String, GraphNode> nodes = chatNodes();
        set(nodes, INTENT, s -> Map.of(ROUTE, "TOOL", TOOL_GROUPS, new ArrayList<>(List.of("MATH")), MAX_RETRIES, 1));
        set(nodes, TOOLS, s -> Map.of(REPLY, "42", AGENT, "TOOLS", PRODUCER, TOOLS, TOOL_FALLBACK, false));

        AssistantState result = runner(nodes).run(input(false, false, null));

        assertEquals(List.of("intent", "loadMemory", "planTools", "tools", "validate", "save"), result.path());
        assertEquals("42", result.reply());
    }

    @Test
    void unavailableToolModelFallsBackToTheSupervisor() {

        Map<String, GraphNode> nodes = chatNodes();
        set(nodes, INTENT, s -> Map.of(ROUTE, "TOOL", TOOL_GROUPS, new ArrayList<>(List.of("MATH")), MAX_RETRIES, 1));
        set(nodes, TOOLS, s -> Map.of(TOOL_FALLBACK, true, REPLY, ""));

        AssistantState result = runner(nodes).run(input(false, false, null));

        assertEquals(List.of("intent", "loadMemory", "planTools", "tools", "supervisor", "generalAgent",
                "supervisor", "compose", "validate", "save"), result.path());
        assertEquals("hello", result.reply());
    }

    // ------------------------------------------------------------ quality loop

    @Test
    void rejectedAnswerIsRetriedWithFeedback() {

        Map<String, GraphNode> nodes = chatNodes();
        set(nodes, VALIDATE, s -> s.attempts() >= 1
                ? Map.of(VALID, true)
                : Map.of(VALID, false, ISSUE, "EMPTY"));
        set(nodes, RETRY, s -> Map.of(ATTEMPTS, s.attempts() + 1, FEEDBACK, "fix it", REPLY, "",
                PLAN_BUILT, false, AGENT_OUTPUTS, new ArrayList<AgentOutput>()));

        AssistantState result = runner(nodes).run(input(false, false, null));

        assertEquals(List.of("intent", "loadMemory", "supervisor", "generalAgent", "supervisor", "compose",
                        "validate", "retry", "supervisor", "generalAgent", "supervisor", "compose", "validate", "save"),
                result.path());
        assertEquals(1, result.attempts());
        assertEquals("fix it", result.feedback());
    }

    @Test
    void answerThatStaysBadGoesToTheFallbackAfterTheLastRetry() {

        Map<String, GraphNode> nodes = chatNodes();
        set(nodes, VALIDATE, s -> Map.of(VALID, false, ISSUE, "EMPTY"));
        set(nodes, RETRY, s -> Map.of(ATTEMPTS, s.attempts() + 1, REPLY, "",
                PLAN_BUILT, false, AGENT_OUTPUTS, new ArrayList<AgentOutput>()));
        set(nodes, FALLBACK, s -> Map.of(REPLY, "sorry", SAVE_REPLY, false));

        AssistantState result = runner(nodes).run(input(false, false, null));

        List<String> path = result.path();
        assertEquals(List.of("validate", "fallback", "save"), path.subList(path.size() - 3, path.size()));
        assertEquals(1, Collections.frequency(path, "retry"));
        assertEquals("sorry", result.reply());
    }

    // ------------------------------------------------------------ human approval

    private static Map<String, GraphNode> approvalNodes(boolean approve) {

        Map<String, GraphNode> nodes = chatNodes();
        set(nodes, INTENT, s -> Map.of(ROUTE, "TOOL", TOOL_GROUPS, new ArrayList<>(List.of("MATH")), MAX_RETRIES, 1));
        set(nodes, PLAN_TOOLS, s -> Map.of(STATUS, STATUS_PENDING_APPROVAL, PENDING_MESSAGE, "waiting"));
        set(nodes, APPROVAL_GATE, s -> Map.of(APPROVED, approve, STATUS, "RUNNING"));
        set(nodes, TOOLS, s -> Map.of(REPLY, "42", AGENT, "TOOLS", PRODUCER, TOOLS, TOOL_FALLBACK, false));

        return nodes;
    }

    @Test
    void approvalPausesBeforeTheGateAndResumesFromTheCheckpoint() {

        GraphRunner runner = runner(approvalNodes(true));

        AssistantState paused = runner.runWithApproval("thread-1", input(false, true, "thread-1"));

        assertFalse(paused.path().contains("approvalGate"), "the gate must not run before the decision");
        assertFalse(paused.path().contains("tools"), "tools must not run before the decision");

        AssistantState done = runner.resume("thread-1");

        assertEquals(List.of("intent", "loadMemory", "planTools", "approvalGate", "tools", "validate", "save"),
                done.path());
        assertEquals("42", done.reply());
        assertEquals(STATUS_COMPLETED, done.status());
    }

    @Test
    void rejectionContinuesWithoutTools() {

        GraphRunner runner = runner(approvalNodes(false));

        runner.runWithApproval("thread-2", input(false, true, "thread-2"));
        AssistantState done = runner.resume("thread-2");

        assertEquals(List.of("intent", "loadMemory", "planTools", "approvalGate", "supervisor", "generalAgent",
                "supervisor", "compose", "validate", "save"), done.path());
        assertFalse(done.path().contains("tools"));
        assertEquals("hello", done.reply());
    }

    @Test
    void twoPausedRunsDoNotMixTheirCheckpoints() {

        GraphRunner runner = runner(approvalNodes(true));

        runner.runWithApproval("thread-a", input(false, true, "thread-a"));
        runner.runWithApproval("thread-b", input(false, true, "thread-b"));

        assertEquals("42", runner.resume("thread-b").reply());
        assertEquals("42", runner.resume("thread-a").reply());
    }

    // ------------------------------------------------------------ failures and state

    @Test
    void httpStatusOfAFailingNodeSurvivesTheGraph() {

        Map<String, GraphNode> nodes = chatNodes();
        set(nodes, INTENT, s -> Map.of(ROUTE, "TOOL", TOOL_GROUPS, new ArrayList<>(List.of("MATH")), MAX_RETRIES, 1));
        set(nodes, TOOLS, s -> {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "model is slow");
        });

        GraphRunner runner = runner(nodes);
        Map<String, Object> input = input(false, false, null);

        ResponseStatusException error = assertThrows(ResponseStatusException.class, () -> runner.run(input));

        assertEquals(503, error.getStatusCode().value());
    }

    @Test
    void stateKeepsOnlyJdkTypes() {

        Map<String, GraphNode> nodes = chatNodes();
        set(nodes, LOAD_MEMORY, s -> Map.of(MEMORY, new ArrayList<>(List.of(new HistoryItem("user", "earlier")))));
        set(nodes, TOOLS, s -> Map.of(TOOL_CALLS, new ArrayList<>(List.of(new ToolCallInfo("calculate", "{}")))));

        AssistantState result = runner(nodes).run(input(false, false, null));

        assertJdkTypesOnly(result.data(), "state");
        assertEquals(List.of(new HistoryItem("user", "earlier")), result.memory());
    }

    @Test
    void missingOrDuplicateNodesAreReportedAtStartup() {

        IllegalStateException missing = assertThrows(IllegalStateException.class,
                () -> new GraphRunner(List.of(node(INTENT, s -> Map.of()))));
        assertTrue(missing.getMessage().startsWith("Missing graph node"), missing.getMessage());

        List<GraphNode> duplicated = new ArrayList<>(nodes().values());
        duplicated.add(node(INTENT, s -> Map.of()));
        IllegalStateException duplicate = assertThrows(IllegalStateException.class, () -> new GraphRunner(duplicated));
        assertTrue(duplicate.getMessage().startsWith("Duplicate graph node"), duplicate.getMessage());
    }
}