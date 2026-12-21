package com.aiassistant.graph.nodes;

import com.aiassistant.dto.ToolCallDto;
import com.aiassistant.graph.ApprovalService;
import com.aiassistant.graph.AssistantState;
import com.aiassistant.graph.BaseNode;
import com.aiassistant.graph.NodeIds;
import com.aiassistant.graph.ToolCallInfo;
import com.aiassistant.graph.support.LlmGateway;
import com.aiassistant.graph.support.PromptComposer;
import com.aiassistant.service.ToolCallingService;
import com.aiassistant.service.ToolCallingUnavailableException;
import com.aiassistant.service.ToolReply;
import com.aiassistant.tool.ToolGroup;
import com.aiassistant.tool.ToolSelection;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The tool path: plan, optionally ask a human, then call the tool model.
 */
public final class ToolNodes {

    private ToolNodes() {
    }

    /**
     * Phase 4: when the user asked for approval, records the request and
     * marks the state PENDING_APPROVAL. The graph is configured to pause
     * right after this node (before the approval gate).
     */
    @Component
    public static class PlanToolsNode extends BaseNode {

        private final ApprovalService approvals;

        public PlanToolsNode(ApprovalService approvals) {
            this.approvals = approvals;
        }

        @Override
        public String id() {
            return NodeIds.PLAN_TOOLS;
        }

        @Override
        protected void run(AssistantState state, Map<String, Object> out) {

            if (!state.requireApproval() || state.threadId() == null) {
                return;
            }

            List<String> names = new ArrayList<>();

            for (String group : state.toolGroups()) {
                names.add(group.toLowerCase().replace('_', ' '));
            }

            String message = "To answer this, the assistant wants to use developer tools ("
                    + String.join(", ", names) + "). "
                    + "Approve to let it continue, or reject to get an "
                    + "answer without tools.";

            approvals.register(
                    state.threadId(),
                    state.userId(),
                    state.chatId(),
                    state.memoryEnabled(),
                    message
            );

            out.put(AssistantState.STATUS, AssistantState.STATUS_PENDING_APPROVAL);
            out.put(AssistantState.PENDING_MESSAGE, message);
        }
    }

    /**
     * Runs after the human answered: reads the decision that the approve
     * endpoint stored and puts it into the state.
     */
    @Component
    public static class ApprovalGateNode extends BaseNode {

        private final ApprovalService approvals;

        public ApprovalGateNode(ApprovalService approvals) {
            this.approvals = approvals;
        }

        @Override
        public String id() {
            return NodeIds.APPROVAL_GATE;
        }

        @Override
        protected void run(AssistantState state, Map<String, Object> out) {

            // No decision means no approval
            boolean approved = approvals.consume(state.threadId()).orElse(false);

            out.put(AssistantState.APPROVED, approved);
            out.put(AssistantState.STATUS, "RUNNING");
            out.put(AssistantState.PENDING_MESSAGE, "");
        }
    }

    /**
     * Phase 3: the existing ToolCallingService. If the tool model cannot be
     * used, the state is marked so the graph answers without tools.
     */
    @Component
    public static class ToolsNode extends BaseNode {

        private static final Logger log = LoggerFactory.getLogger(ToolsNode.class);

        private final ToolCallingService toolCallingService;

        private final PromptComposer composer;

        public ToolsNode(
                ToolCallingService toolCallingService,
                PromptComposer composer) {

            this.toolCallingService = toolCallingService;
            this.composer = composer;
        }

        @Override
        public String id() {
            return NodeIds.TOOLS;
        }

        @Override
        protected void run(AssistantState state, Map<String, Object> out) {

            List<ToolGroup> groups = new ArrayList<>();

            for (String name : state.toolGroups()) {
                groups.add(ToolGroup.valueOf(name));
            }

            String roleId = state.role() == null ? "general-developer" : state.role();

            try {
                ToolReply reply = toolCallingService.run(
                        composer.systemPrompt(roleId, state, ""),
                        LlmGateway.toMessages(state.memory()),
                        composer.userContent(state, ""),
                        new ToolSelection(groups)
                );

                ArrayList<ToolCallInfo> calls = new ArrayList<>();

                for (ToolCallDto call : reply.toolCalls()) {
                    calls.add(new ToolCallInfo(call.name(), call.arguments()));
                }

                out.put(AssistantState.REPLY, reply.text());
                out.put(AssistantState.TOOL_CALLS, calls);
                out.put(AssistantState.AGENT, "TOOLS");
                out.put(AssistantState.PRODUCER, NodeIds.TOOLS);
                out.put(AssistantState.TOOL_FALLBACK, false);

            } catch (ToolCallingUnavailableException ex) {

                log.warn("Tool calling unavailable, answering without tools: {}",
                        ex.getMessage());

                out.put(AssistantState.TOOL_FALLBACK, true);
                out.put(AssistantState.REPLY, "");
            }
        }
    }
}