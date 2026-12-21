package com.aiassistant.graph.nodes;

import com.aiassistant.graph.AgentOutput;
import com.aiassistant.graph.AssistantState;
import com.aiassistant.graph.BaseNode;
import com.aiassistant.graph.NodeIds;
import com.aiassistant.graph.ToolCallInfo;
import com.aiassistant.graph.support.ChatSessions;
import com.aiassistant.graph.support.ReplyValidator;
import com.aiassistant.graph.support.ReplyValidator.Issue;
import com.aiassistant.service.ChatHistoryService;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Map;

/**
 * Phase 4: validation, retry (a cycle), the last-resort fallback and the
 * final save.
 */
public final class QualityNodes {

    private QualityNodes() {
    }

    /** Checks the answer for typical small-model failures. */
    @Component
    public static class ValidateNode extends BaseNode {

        private static final Logger log = LoggerFactory.getLogger(ValidateNode.class);

        @Override
        public String id() {
            return NodeIds.VALIDATE;
        }

        @Override
        protected void run(AssistantState state, Map<String, Object> out) {

            Issue issue = ReplyValidator.check(state.reply(), state.useRag());

            if (issue != null) {
                log.info("Answer rejected: {} (attempt {})", issue, state.attempts() + 1);
            }

            out.put(AssistantState.VALID, issue == null);
            out.put(AssistantState.ISSUE, issue == null ? "" : issue.name());
        }
    }

    /**
     * Prepares another attempt: counts it, tells the model what was wrong
     * and clears everything the rejected attempt produced.
     */
    @Component
    public static class RetryNode extends BaseNode {

        @Override
        public String id() {
            return NodeIds.RETRY;
        }

        @Override
        protected void run(AssistantState state, Map<String, Object> out) {

            Issue issue = Issue.valueOf(state.issue());

            out.put(AssistantState.ATTEMPTS, state.attempts() + 1);
            out.put(AssistantState.FEEDBACK, issue.feedback());
            out.put(AssistantState.REPLY, "");
            out.put(AssistantState.PLAN_BUILT, false);
            out.put(AssistantState.TOOL_FALLBACK, false);
            out.put(AssistantState.AGENT_OUTPUTS, new ArrayList<AgentOutput>());
            out.put(AssistantState.TOOL_CALLS, new ArrayList<ToolCallInfo>());
        }
    }

    /**
     * Retries are used up. A cut-off code block is repaired and kept; any
     * other bad answer is replaced by an honest message and not saved.
     */
    @Component
    public static class FallbackNode extends BaseNode {

        @Override
        public String id() {
            return NodeIds.FALLBACK;
        }

        @Override
        protected void run(AssistantState state, Map<String, Object> out) {

            Issue issue = Issue.valueOf(state.issue());
            String reply = state.reply();

            if (issue == Issue.UNFINISHED_CODE && !reply.isBlank()) {
                out.put(AssistantState.REPLY,
                        reply + "\n```\n\n_(The answer may be incomplete.)_");
                out.put(AssistantState.SAVE_REPLY, true);
                return;
            }

            out.put(AssistantState.REPLY,
                    "I couldn't produce a reliable answer. Please try again "
                            + "or rephrase the question.");
            out.put(AssistantState.SAVE_REPLY, false);
        }
    }

    /** Stores the exchange, unless the chat was cleared in the meantime. */
    @Component
    public static class SaveNode extends BaseNode {

        private static final Logger log = LoggerFactory.getLogger(SaveNode.class);

        private final ChatHistoryService chatHistoryService;

        private final ChatSessions sessions;

        public SaveNode(
                ChatHistoryService chatHistoryService,
                ChatSessions sessions) {

            this.chatHistoryService = chatHistoryService;
            this.sessions = sessions;
        }

        @Override
        public String id() {
            return NodeIds.SAVE;
        }

        @Override
        protected void run(AssistantState state, Map<String, Object> out) {

            if (state.memoryEnabled() && state.saveReply() && !state.reply().isBlank()) {

                boolean saved = sessions.commitIfCurrent(
                        state.userId(),
                        state.chatId(),
                        state.epoch(),
                        () -> chatHistoryService.saveExchange(
                                state.chatId(),
                                state.userId(),
                                state.message(),
                                state.reply()
                        )
                );

                if (!saved) {
                    log.info("Chat {} for user {} was cleared while generating; "
                            + "reply not stored", state.chatId(), state.userId());
                }
            }

            out.put(AssistantState.STATUS, AssistantState.STATUS_COMPLETED);
        }
    }
}