package com.aiassistant.graph.nodes;

import com.aiassistant.dto.HistoryMessageDto;
import com.aiassistant.graph.AssistantRouting;
import com.aiassistant.graph.AssistantState;
import com.aiassistant.graph.BaseNode;
import com.aiassistant.graph.HistoryItem;
import com.aiassistant.graph.NodeIds;
import com.aiassistant.graph.support.ChatSessions;
import com.aiassistant.graph.support.LlmGateway;
import com.aiassistant.service.ChatHistoryService;
import com.aiassistant.tool.ToolGroup;
import com.aiassistant.tool.ToolRouter;
import com.aiassistant.tool.ToolSelection;

import dev.langchain4j.data.message.ChatMessage;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The first two steps of every run.
 */
public final class RoutingNodes {

    private RoutingNodes() {
    }

    /** Document questions and tool questions need more context than chat. */
    private static final int CONTEXT_MESSAGES = 6;

    private static final int CHAT_MESSAGES = 20;

    /**
     * Phase 2: classifies the request.
     *
     * RAG  - the user switched documents on
     * TOOL - the router found tool groups that fit the message
     * CHAT - everything else
     */
    @Component
    public static class IntentNode extends BaseNode {

        private final ToolRouter toolRouter;

        private final int maxRetries;

        public IntentNode(
                ToolRouter toolRouter,
                @Value("${graph.max-retries:1}") int maxRetries) {

            this.toolRouter = toolRouter;
            this.maxRetries = maxRetries;
        }

        @Override
        public String id() {
            return NodeIds.INTENT;
        }

        @Override
        protected void run(AssistantState state, Map<String, Object> out) {

            ToolSelection selection = state.useTools()
                    ? toolRouter.select(state.message())
                    : ToolSelection.none();

            ArrayList<String> groups = new ArrayList<>();

            for (ToolGroup group : selection.groups()) {
                groups.add(group.name());
            }

            String route;

            if (state.useRag()) {
                route = AssistantRouting.ROUTE_RAG;
            } else if (selection.hasTools()) {
                route = AssistantRouting.ROUTE_TOOL;
            } else {
                route = AssistantRouting.ROUTE_CHAT;
            }

            out.put(AssistantState.ROUTE, route);
            out.put(AssistantState.TOOL_GROUPS, groups);
            out.put(AssistantState.MAX_RETRIES, maxRetries);
        }
    }

    /**
     * Loads the recent messages of the conversation (or restores the history
     * sent by the client). Does nothing when memory is switched off.
     */
    @Component
    public static class LoadMemoryNode extends BaseNode {

        private final ChatHistoryService chatHistoryService;

        private final ChatSessions sessions;

        public LoadMemoryNode(
                ChatHistoryService chatHistoryService,
                ChatSessions sessions) {

            this.chatHistoryService = chatHistoryService;
            this.sessions = sessions;
        }

        @Override
        public String id() {
            return NodeIds.LOAD_MEMORY;
        }

        @Override
        protected void run(AssistantState state, Map<String, Object> out) {

            if (!state.memoryEnabled()) {
                out.put(AssistantState.MEMORY, new ArrayList<HistoryItem>());
                out.put(AssistantState.HAS_HISTORY, false);
                return;
            }

            String userId = state.userId();
            String chatId = state.chatId();

            // Read before anything else: a later clear invalidates this run
            long epoch = sessions.epoch(userId, chatId);

            int limit = state.useRag() || !state.toolGroups().isEmpty()
                    ? CONTEXT_MESSAGES
                    : CHAT_MESSAGES;

            List<ChatMessage> memory =
                    chatHistoryService.loadRecent(chatId, userId, limit);

            // Nothing stored yet: restore context sent by the client
            if (memory.isEmpty() && !state.history().isEmpty()) {
                memory = chatHistoryService.seed(
                        chatId,
                        userId,
                        toDtos(state.history()),
                        limit
                );
            }

            List<HistoryItem> items = LlmGateway.toItems(memory);

            out.put(AssistantState.MEMORY, new ArrayList<>(items));
            out.put(AssistantState.HAS_HISTORY, !items.isEmpty());
            out.put(AssistantState.EPOCH, epoch);
        }

        private List<HistoryMessageDto> toDtos(List<HistoryItem> items) {

            List<HistoryMessageDto> dtos = new ArrayList<>();

            for (HistoryItem item : items) {
                dtos.add(new HistoryMessageDto(item.role(), item.content()));
            }

            return dtos;
        }
    }
}