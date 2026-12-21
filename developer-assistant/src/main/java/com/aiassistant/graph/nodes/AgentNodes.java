package com.aiassistant.graph.nodes;

import com.aiassistant.graph.AgentOutput;
import com.aiassistant.graph.AssistantState;
import com.aiassistant.graph.BaseNode;
import com.aiassistant.graph.NodeIds;
import com.aiassistant.graph.ToolCallInfo;
import com.aiassistant.graph.support.AgentPlanner;
import com.aiassistant.graph.support.AgentType;
import com.aiassistant.graph.support.CodeSmellScanner;
import com.aiassistant.graph.support.LlmGateway;
import com.aiassistant.graph.support.PromptComposer;
import com.aiassistant.graph.support.StackTraceParser;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Phase 5: the supervisor and the specialist agents.
 *
 * The supervisor builds a plan (one agent, or two for a mixed question) and
 * hands the question to the agents one after the other. After each agent
 * the graph returns to the supervisor, which is a cycle. When no agent is
 * left, the compose node combines their answers.
 */
public final class AgentNodes {

    private AgentNodes() {
    }

    @Component
    public static class SupervisorNode extends BaseNode {

        private static final Logger log = LoggerFactory.getLogger(SupervisorNode.class);

        private final AgentPlanner planner;

        public SupervisorNode(AgentPlanner planner) {
            this.planner = planner;
        }

        @Override
        public String id() {
            return NodeIds.SUPERVISOR;
        }

        @Override
        protected void run(AssistantState state, Map<String, Object> out) {

            List<String> remaining = new ArrayList<>();

            if (state.planBuilt()) {
                remaining.addAll(state.plan());
            } else {
                for (AgentType agent : planner.plan(state.message(), state.role())) {
                    remaining.add(agent.name());
                }

                out.put(AssistantState.PLAN_BUILT, true);
                out.put(AssistantState.AGENT_OUTPUTS, new ArrayList<AgentOutput>());

                log.info("Supervisor plan: {}", remaining);
            }

            String next = remaining.isEmpty() ? "DONE" : remaining.remove(0);

            out.put(AssistantState.PLAN, new ArrayList<>(remaining));
            out.put(AssistantState.NEXT_AGENT, next);
        }
    }

    /** Shared behaviour of the specialist agents. */
    public abstract static class AbstractAgentNode extends BaseNode {

        private final LlmGateway gateway;

        private final PromptComposer composer;

        protected AbstractAgentNode(LlmGateway gateway, PromptComposer composer) {
            this.gateway = gateway;
            this.composer = composer;
        }

        protected abstract AgentType type();

        /** Extra instructions for this agent's system prompt. */
        protected String instructions() {
            return "";
        }

        /** Facts the agent finds with plain code before the model runs. */
        protected String analysis(AssistantState state) {
            return "";
        }

        @Override
        protected void run(AssistantState state, Map<String, Object> out) {

            AgentType type = type();

            // The general agent follows the mode the user picked
            String roleId = type == AgentType.GENERAL && state.role() != null
                    ? state.role()
                    : type.roleId();

            String system = composer.systemPrompt(roleId, state, instructions());
            String user = composer.userContent(state, withEarlierWork(state));

            String text = gateway.generate(system, state.memory(), user);

            ArrayList<AgentOutput> outputs = new ArrayList<>(state.agentOutputs());
            outputs.add(new AgentOutput(type.name(), text));

            out.put(AssistantState.AGENT_OUTPUTS, outputs);
        }

        // An agent that runs second sees what the first one found
        private String withEarlierWork(AssistantState state) {

            StringBuilder context = new StringBuilder();

            for (AgentOutput earlier : state.agentOutputs()) {
                context.append("Earlier work by the ")
                        .append(AgentType.valueOf(earlier.agent()).title())
                        .append(" agent:\n")
                        .append(earlier.text())
                        .append("\n\n");
            }

            context.append(analysis(state));

            return context.toString().trim();
        }
    }

    @Component
    public static class GeneralAgentNode extends AbstractAgentNode {

        public GeneralAgentNode(LlmGateway gateway, PromptComposer composer) {
            super(gateway, composer);
        }

        @Override
        public String id() {
            return NodeIds.GENERAL_AGENT;
        }

        @Override
        protected AgentType type() {
            return AgentType.GENERAL;
        }
    }

    @Component
    public static class TutorAgentNode extends AbstractAgentNode {

        public TutorAgentNode(LlmGateway gateway, PromptComposer composer) {
            super(gateway, composer);
        }

        @Override
        public String id() {
            return NodeIds.TUTOR_AGENT;
        }

        @Override
        protected AgentType type() {
            return AgentType.TUTOR;
        }

        @Override
        protected String instructions() {
            return """
                    TEACHING APPROACH:

                    - Start with a one-sentence definition of the concept.
                    - Show one small, runnable Java example.
                    - Point out one or two common mistakes.
                    - End with a short question the learner can answer to
                      check their understanding.
                    """;
        }
    }

    @Component
    public static class DebuggerAgentNode extends AbstractAgentNode {

        public DebuggerAgentNode(LlmGateway gateway, PromptComposer composer) {
            super(gateway, composer);
        }

        @Override
        public String id() {
            return NodeIds.DEBUGGER_AGENT;
        }

        @Override
        protected AgentType type() {
            return AgentType.DEBUGGER;
        }

        @Override
        protected String instructions() {
            return """
                    DEBUGGING APPROACH:

                    - State the most likely root cause first.
                    - Explain why it happens in two or three sentences.
                    - Give the concrete fix with a short code example.
                    - Mention one way to confirm the fix worked.
                    - Use the parsed stack trace facts when they are given.
                    """;
        }

        @Override
        protected String analysis(AssistantState state) {
            return StackTraceParser.summarize(state.message());
        }
    }

    @Component
    public static class ReviewerAgentNode extends AbstractAgentNode {

        public ReviewerAgentNode(LlmGateway gateway, PromptComposer composer) {
            super(gateway, composer);
        }

        @Override
        public String id() {
            return NodeIds.REVIEWER_AGENT;
        }

        @Override
        protected AgentType type() {
            return AgentType.REVIEWER;
        }

        @Override
        protected String instructions() {
            return """
                    REVIEW APPROACH:

                    - List the findings from most to least important.
                    - For each finding say what is wrong, why it matters and
                      how to fix it.
                    - Check bugs, error handling, security, performance and
                      readability.
                    - Use the static scan findings when they are given, but
                      drop any that do not apply.
                    """;
        }

        @Override
        protected String analysis(AssistantState state) {
            return CodeSmellScanner.scan(state.message());
        }
    }

    /** Combines the answers of the agents that ran. */
    @Component
    public static class ComposeNode extends BaseNode {

        @Override
        public String id() {
            return NodeIds.COMPOSE;
        }

        @Override
        protected void run(AssistantState state, Map<String, Object> out) {

            List<AgentOutput> outputs = state.agentOutputs();

            String reply;

            if (outputs.isEmpty()) {
                reply = "";
            } else if (outputs.size() == 1) {
                reply = outputs.get(0).text();
            } else {
                StringBuilder combined = new StringBuilder();

                for (AgentOutput output : outputs) {

                    if (combined.length() > 0) {
                        combined.append("\n\n");
                    }

                    combined.append("## ")
                            .append(AgentType.valueOf(output.agent()).title())
                            .append("\n\n")
                            .append(output.text());
                }

                reply = combined.toString();
            }

            List<String> names = new ArrayList<>();

            for (AgentOutput output : outputs) {
                names.add(output.agent());
            }

            out.put(AssistantState.REPLY, reply);
            out.put(AssistantState.AGENT, String.join("+", names));
            out.put(AssistantState.PRODUCER, NodeIds.COMPOSE);
            out.put(AssistantState.TOOL_CALLS, new ArrayList<ToolCallInfo>());
        }
    }
}