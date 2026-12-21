package com.aiassistant.graph;

import com.aiassistant.graph.support.AgentPlanner;
import com.aiassistant.graph.support.AgentType;
import com.aiassistant.graph.support.CodeSmellScanner;
import com.aiassistant.graph.support.QuerySplitter;
import com.aiassistant.graph.support.ReplyValidator;
import com.aiassistant.graph.support.ReplyValidator.Issue;
import com.aiassistant.graph.support.StackTraceParser;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Pure logic of the graph: agent choice, answer validation, helpers, routing
 * labels and the state conversions. No framework, no model, no database.
 */
class GraphLogicTest {

    private final AgentPlanner planner = new AgentPlanner();

    private static final String TRACE = "java.lang.NullPointerException: Cannot invoke \"String.length()\"\n"
            + "\tat com.example.shop.OrderService.total(OrderService.java:42)\n"
            + "\tat org.springframework.aop.Foo.invoke(Foo.java:10)\n";

    // ------------------------------------------------------------ supervisor planning

    @Test
    void plainQuestionGoesToTheGeneralAgent() {
        assertEquals(List.of(AgentType.GENERAL), planner.plan("Suggest a name for a class", null));
    }

    @Test
    void javaConceptQuestionGoesToTheTutor() {
        assertEquals(List.of(AgentType.TUTOR), planner.plan("What is polymorphism in Java?", null));
        assertEquals(List.of(AgentType.TUTOR), planner.plan("Explain how HashMap works in Java", null));
    }

    @Test
    void errorsGoToTheDebugger() {
        assertEquals(List.of(AgentType.DEBUGGER), planner.plan("I get a NullPointerException", null));
        assertEquals(List.of(AgentType.DEBUGGER), planner.plan("Why?\n" + TRACE, null));
        assertEquals(List.of(AgentType.DEBUGGER), planner.plan("I'm getting an exception when saving", null));
    }

    @Test
    void reviewRequestsGoToTheReviewerEvenWhenTheCodeContainsExceptions() {
        assertEquals(List.of(AgentType.REVIEWER), planner.plan("Can you review my service class?", null));
        assertEquals(List.of(AgentType.REVIEWER),
                planner.plan("Review this code: try { run(); } catch (Exception e) { }", null));
        assertEquals(List.of(AgentType.REVIEWER), planner.plan("review e.printStackTrace();", null));
    }

    @Test
    void mixedRequestRunsTheDebuggerThenTheReviewer() {
        assertEquals(List.of(AgentType.DEBUGGER, AgentType.REVIEWER),
                planner.plan("debug this crash and review it", null));
    }

    @Test
    void theModeChosenByTheUserWins() {
        assertEquals(List.of(AgentType.TUTOR), planner.plan("I get a NullPointerException", "java-tutor"));
        assertEquals(List.of(AgentType.REVIEWER), planner.plan("anything", "code-reviewer"));
        assertEquals(List.of(AgentType.DEBUGGER), planner.plan("anything", "debugging-assistant"));
    }

    // ------------------------------------------------------------ validation

    @Test
    void validatorAcceptsGoodAnswersAndFlagsTypicalFailures() {
        assertNull(ReplyValidator.check("Fine.\n```java\nint a;\n```", false));
        assertEquals(Issue.EMPTY, ReplyValidator.check("  ", false));
        assertEquals(Issue.UNFINISHED_CODE, ReplyValidator.check("```java\nint a;", false));
        assertEquals(Issue.REPETITION, ReplyValidator.check("the same line again\n".repeat(4), false));
        assertEquals(Issue.PROMPT_LEAK, ReplyValidator.check("TOOL USE: you have tools", false));
        assertNull(ReplyValidator.check("ok\n".repeat(10), false));
    }

    @Test
    void noAccessClaimIsOnlyAProblemInDocumentMode() {
        assertNull(ReplyValidator.check("I can't access the PDF.", false));
        assertEquals(Issue.NO_ACCESS_CLAIM, ReplyValidator.check("I can't access the PDF.", true));
    }

    // ------------------------------------------------------------ helpers

    @Test
    void compoundQuestionsAreSplitIntoSearchQueries() {
        assertEquals(List.of("What are the payment terms?", "what is the refund policy?"),
                QuerySplitter.split("What are the payment terms? and what is the refund policy?"));
        assertTrue(QuerySplitter.split("What are the payment terms?").isEmpty());
        assertTrue(QuerySplitter.split("a? b?").isEmpty());
    }

    @Test
    void stackTraceIsSummarized() {
        String summary = StackTraceParser.summarize(TRACE);

        assertTrue(summary.contains("java.lang.NullPointerException"), summary);
        assertTrue(summary.contains("com.example.shop.OrderService.total (OrderService.java:42)"), summary);
        assertEquals("", StackTraceParser.summarize("hello world"));
    }

    @Test
    void codeSmellsAreFound() {
        String scan = CodeSmellScanner.scan(
                "String q = \"SELECT * FROM t WHERE id=\" + id; catch (Exception e) {} e.printStackTrace();");

        assertTrue(scan.contains("SQL built"), scan);
        assertTrue(scan.contains("Empty catch"), scan);
        assertTrue(scan.contains("printStackTrace"), scan);
        assertEquals("", CodeSmellScanner.scan("int a = 1;"));
    }

    // ------------------------------------------------------------ routing labels

    @Test
    void routingLabels() {
        assertEquals("RAG", AssistantRouting.afterIntent(state("route", "RAG")));
        assertEquals("MEMORY", AssistantRouting.afterIntent(state("route", "CHAT")));

        assertEquals("EMPTY", AssistantRouting.afterRetrieve(state("ragContext", "")));
        assertEquals("OK", AssistantRouting.afterRetrieve(state("ragContext", "text")));

        assertEquals("RESEARCH", AssistantRouting.afterMemory(state("route", "RAG")));
        assertEquals("TOOLS", AssistantRouting.afterMemory(state("route", "RAG", "toolGroups", new ArrayList<>(List.of("MATH")))));
        assertEquals("TOOLS", AssistantRouting.afterMemory(state("route", "TOOL")));
        assertEquals("SUPERVISOR", AssistantRouting.afterMemory(state("route", "CHAT")));

        assertEquals("RUN", AssistantRouting.afterPlan(state("requireApproval", true)));
        assertEquals("APPROVAL", AssistantRouting.afterPlan(state("requireApproval", true, "threadId", "t")));

        assertEquals("APPROVED", AssistantRouting.afterApproval(state("approved", true)));
        assertEquals("REJECTED", AssistantRouting.afterApproval(state("approved", false)));
        assertEquals("REJECTED_RAG", AssistantRouting.afterApproval(state("approved", false, "useRag", true)));

        assertEquals("FALLBACK", AssistantRouting.afterTools(state("toolFallback", true)));
        assertEquals("OK", AssistantRouting.afterTools(state("toolFallback", false)));

        assertEquals("DONE", AssistantRouting.nextAgent(state()));
        assertEquals("TUTOR", AssistantRouting.nextAgent(state("nextAgent", "TUTOR")));

        assertEquals("OK", AssistantRouting.afterValidate(state("valid", true)));
        assertEquals("RETRY", AssistantRouting.afterValidate(state("valid", false, "attempts", 0, "maxRetries", 1)));
        assertEquals("GIVE_UP", AssistantRouting.afterValidate(state("valid", false, "attempts", 1, "maxRetries", 1)));

        assertEquals("TOOLS", AssistantRouting.afterRetry(state("producer", "tools")));
        assertEquals("RESEARCHER", AssistantRouting.afterRetry(state("producer", "researcherAgent")));
        assertEquals("SUPERVISOR", AssistantRouting.afterRetry(state("producer", "compose")));
    }

    // ------------------------------------------------------------ state conversions

    @Test
    void recordsAreStoredAsMapsAndReadBackAsRecords() {

        Map<String, Object> input = AssistantState.input("u1", "c1", "hi", null, null, null, null, true,
                List.of(new HistoryItem("user", "q")), false, List.of(), true, false, null);

        assertTrue(((List<?>) input.get("history")).get(0) instanceof Map<?, ?>);
        assertEquals(List.of(new HistoryItem("user", "q")), new AssistantState(input).history());

        Map<String, Object> changes = new HashMap<>();
        changes.put("agentOutputs", new ArrayList<>(List.of(new AgentOutput("TUTOR", "text"))));
        changes.put("toolCalls", new ArrayList<>(List.of(new ToolCallInfo("calculate", "{}"))));
        AssistantState.normalize(changes);

        AssistantState state = new AssistantState(changes);
        assertEquals(List.of(new AgentOutput("TUTOR", "text")), state.agentOutputs());
        assertEquals(List.of(new ToolCallInfo("calculate", "{}")), state.toolCalls());
    }

    private static AssistantState state(Object... keysAndValues) {

        Map<String, Object> data = new HashMap<>();

        for (int i = 0; i < keysAndValues.length; i += 2) {
            data.put((String) keysAndValues[i], keysAndValues[i + 1]);
        }

        return new AssistantState(data);
    }
}