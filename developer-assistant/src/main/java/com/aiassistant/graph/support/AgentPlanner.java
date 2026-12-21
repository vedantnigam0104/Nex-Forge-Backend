package com.aiassistant.graph.support;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Decides which specialist agents answer a question and in which order.
 *
 * An assistant mode picked by the user always wins. In the general mode the
 * message itself is inspected. A question that mixes debugging and review
 * is answered by the debugger first and then by the reviewer.
 */
@Component
public class AgentPlanner {

    private static final int FLAGS = Pattern.CASE_INSENSITIVE | Pattern.DOTALL;

    private static final Pattern STACK_TRACE = Pattern.compile(
            "(?m)^\\s*at\\s+[\\w.$<>]+\\([\\w.]*:?\\d*\\)"
                    + "|Exception in thread"
                    + "|\\bCaused by:"
                    + "|\\b(?:[a-z_][\\w]*\\.)+[A-Z][\\w$]*(?:Exception|Error)\\b");

    // The bare word "exception" is not a signal: code that is sent for a
    // review is full of "catch (Exception e)".
    private static final Pattern DEBUG_WORDS = Pattern.compile(
            "\\b(?:stack ?trace|nullpointer\\w*|classnotfound\\w*|nosuchmethod\\w*"
                    + "|outofmemory\\w*|stackoverflow\\w*|bug|crash(?:es|ed)?|debug"
                    + "|not working|doesn'?t work|fails? to|failing"
                    + "|errors? (?:when|while|in|on)"
                    + "|exceptions? (?:when|while|is|was|occurs?|happens?|at)"
                    + "|(?:an?|the|this|that|unhandled|unexpected|get|getting|got|throws?|threw|throwing)"
                    + "\\s+(?:\\w+\\s+)?exception)\\b", FLAGS);

    private static final Pattern REVIEW_WORDS = Pattern.compile(
            "\\b(?:review|refactor|code smells?|critique|clean up|any issues"
                    + "|improve (?:this|my) code|best practices (?:for|in) (?:this|my))\\b", FLAGS);

    private static final Pattern TUTOR_WORDS = Pattern.compile(
            "\\b(?:teach|explain|what is|what are|what's|difference between|how does|how do"
                    + "|why do we|tutorial|learn|understand|interview)\\b", FLAGS);

    private static final Pattern JAVA_TOPICS = Pattern.compile(
            "\\b(?:java|jvm|spring|jpa|hibernate|streams?|collections?|hashmap|arraylist|generics"
                    + "|lambdas?|multithreading|concurrency|garbage collection|polymorphism"
                    + "|inheritance|interface|abstract class|solid|oop|dsa|bean|autowired|maven)\\b", FLAGS);

    /** The agents for this question, never empty. */
    public List<AgentType> plan(String message, String role) {

        List<AgentType> agents = new ArrayList<>();

        String mode = role == null ? "" : role.trim().toLowerCase(Locale.ROOT);

        switch (mode) {
            case "java-tutor" -> agents.add(AgentType.TUTOR);
            case "code-reviewer" -> agents.add(AgentType.REVIEWER);
            case "debugging-assistant" -> agents.add(AgentType.DEBUGGER);
            default -> agents.addAll(infer(message == null ? "" : message));
        }

        return agents;
    }

    private List<AgentType> infer(String message) {

        boolean debug = STACK_TRACE.matcher(message).find()
                || DEBUG_WORDS.matcher(message).find();

        boolean review = REVIEW_WORDS.matcher(message).find();

        boolean tutor = !debug && !review
                && TUTOR_WORDS.matcher(message).find()
                && JAVA_TOPICS.matcher(message).find();

        if (debug && review) {
            return List.of(AgentType.DEBUGGER, AgentType.REVIEWER);
        }

        if (debug) {
            return List.of(AgentType.DEBUGGER);
        }

        if (review) {
            return List.of(AgentType.REVIEWER);
        }

        if (tutor) {
            return List.of(AgentType.TUTOR);
        }

        return List.of(AgentType.GENERAL);
    }
}