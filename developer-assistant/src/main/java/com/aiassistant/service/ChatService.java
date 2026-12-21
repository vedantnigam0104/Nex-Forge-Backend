package com.aiassistant.service;

import com.aiassistant.dto.ChatResponseDto;
import com.aiassistant.dto.HistoryMessageDto;
import com.aiassistant.dto.ToolCallDto;
import com.aiassistant.graph.ApprovalService;
import com.aiassistant.graph.AssistantState;
import com.aiassistant.graph.GraphRunner;
import com.aiassistant.graph.HistoryItem;
import com.aiassistant.graph.ToolCallInfo;
import com.aiassistant.graph.support.ChatSessions;
import com.aiassistant.tool.ToolRouter;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Entry point of the chat API. It validates the request and hands the work
 * to the LangGraph4j assistant graph (see AssistantGraphBuilder). The
 * request and response formats are the same as before; the response only
 * gained a few optional fields.
 */
@Service
public class ChatService {

    private static final int MAX_CHAT_ID_LENGTH = 100;

    private final GraphRunner graphRunner;

    private final ChatSessions sessions;

    private final ChatHistoryService chatHistoryService;

    private final ToolRouter toolRouter;

    private final ApprovalService approvals;

    public ChatService(
            GraphRunner graphRunner,
            ChatSessions sessions,
            ChatHistoryService chatHistoryService,
            ToolRouter toolRouter,
            ApprovalService approvals) {

        this.graphRunner = graphRunner;
        this.sessions = sessions;
        this.chatHistoryService = chatHistoryService;
        this.toolRouter = toolRouter;
        this.approvals = approvals;
    }

    /*
     * The original chat method, unchanged for existing callers.
     *
     * userId must come from the authenticated SecurityContext.
     * Do not accept it directly from the frontend.
     */
    public ChatResponseDto chat(
            String userId,
            String chatId,
            String message,
            String role,
            String programmingLanguage,
            String experienceLevel,
            String responseStyle,
            Boolean memoryEnabled,
            List<HistoryMessageDto> history,
            Boolean useRag,
            List<String> documentIds,
            Boolean useTools) {

        return chat(
                userId,
                chatId,
                message,
                role,
                programmingLanguage,
                experienceLevel,
                responseStyle,
                memoryEnabled,
                history,
                useRag,
                documentIds,
                useTools,
                null
        );
    }

    /*
     * Chat with optional human approval: with requireApproval=true the
     * workflow pauses before tools run and returns PENDING_APPROVAL.
     */
    public ChatResponseDto chat(
            String userId,
            String chatId,
            String message,
            String role,
            String programmingLanguage,
            String experienceLevel,
            String responseStyle,
            Boolean memoryEnabled,
            List<HistoryMessageDto> history,
            Boolean useRag,
            List<String> documentIds,
            Boolean useTools,
            Boolean requireApproval) {

        validateUserId(userId);
        validateChatId(chatId);
        validateMessage(message);

        boolean useMemory = memoryEnabled == null || memoryEnabled;
        boolean ragEnabled = Boolean.TRUE.equals(useRag);
        boolean toolsEnabled = useTools == null || useTools;

        // Only a request that really needs tools can pause for approval, so
        // only those runs keep checkpoints
        boolean approvalRun = Boolean.TRUE.equals(requireApproval)
                && toolsEnabled
                && toolRouter.select(message).hasTools();

        String threadId = approvalRun ? UUID.randomUUID().toString() : null;

        Map<String, Object> input = AssistantState.input(
                userId,
                chatId,
                message,
                role,
                programmingLanguage,
                experienceLevel,
                responseStyle,
                useMemory,
                toHistoryItems(history),
                ragEnabled,
                documentIds,
                toolsEnabled,
                approvalRun,
                threadId
        );

        Supplier<AssistantState> run = approvalRun
                ? () -> graphRunner.runWithApproval(threadId, input)
                : () -> graphRunner.run(input);

        // One reply at a time per conversation (memory-off chats share nothing)
        AssistantState result = useMemory
                ? sessions.withGenerationLock(userId, chatId, run)
                : run.get();

        if (approvalRun) {
            Optional<String> waiting = approvals.pendingMessage(threadId);

            if (waiting.isPresent()) {
                return pendingResponse(chatId, threadId, waiting.get(), result);
            }
        }

        return toResponse(result);
    }

    /*
     * Continues a workflow that is waiting for a human decision.
     */
    public ChatResponseDto resume(String userId, String threadId, Boolean approved) {

        validateUserId(userId);

        if (threadId == null || threadId.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "threadId is required");
        }

        if (approved == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "approved must be true or false");
        }

        ApprovalService.Pending pending = approvals.decide(threadId, userId, approved);

        Supplier<AssistantState> run = () -> graphRunner.resume(threadId);

        AssistantState result = pending.memoryEnabled()
                ? sessions.withGenerationLock(userId, pending.chatId(), run)
                : run.get();

        return toResponse(result);
    }

    /*
     * Clear conversation.
     *
     * Both userId and chatId are required. Replies that are still being
     * generated for this conversation are not saved afterwards.
     */
    public void clearChat(String userId, String chatId) {

        validateUserId(userId);
        validateChatId(chatId);

        sessions.clear(
                userId,
                chatId,
                () -> chatHistoryService.clear(chatId, userId)
        );
    }

    // ----------------------------------------------------------- mapping

    private ChatResponseDto toResponse(AssistantState state) {

        boolean pending = AssistantState.STATUS_PENDING_APPROVAL.equals(state.status());

        List<ToolCallDto> toolCalls = new ArrayList<>();

        for (ToolCallInfo call : state.toolCalls()) {
            toolCalls.add(new ToolCallDto(call.name(), call.arguments()));
        }

        return new ChatResponseDto(
                state.chatId(),
                pending ? state.pendingMessage() : state.reply(),
                toolCalls,
                pending ? AssistantState.STATUS_PENDING_APPROVAL
                        : AssistantState.STATUS_COMPLETED,
                pending ? state.threadId() : null,
                state.agent().isBlank() ? null : state.agent(),
                state.route().isBlank() ? null : state.route(),
                state.path()
        );
    }

    private ChatResponseDto pendingResponse(
            String chatId,
            String threadId,
            String message,
            AssistantState state) {

        return new ChatResponseDto(
                chatId,
                message,
                List.of(),
                AssistantState.STATUS_PENDING_APPROVAL,
                threadId,
                null,
                state.route().isBlank() ? null : state.route(),
                state.path()
        );
    }

    private List<HistoryItem> toHistoryItems(List<HistoryMessageDto> history) {

        List<HistoryItem> items = new ArrayList<>();

        if (history == null) {
            return items;
        }

        for (HistoryMessageDto item : history) {

            if (item != null
                    && item.role() != null
                    && item.content() != null
                    && !item.content().isBlank()) {

                items.add(new HistoryItem(item.role(), item.content()));
            }
        }

        return items;
    }

    // -------------------------------------------------------- validation

    private void validateUserId(String userId) {

        if (userId == null || userId.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "Authenticated user is required"
            );
        }
    }

    private void validateChatId(String chatId) {

        if (chatId == null || chatId.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Chat ID cannot be empty"
            );
        }

        if (chatId.length() > MAX_CHAT_ID_LENGTH) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Chat ID cannot be longer than "
                            + MAX_CHAT_ID_LENGTH + " characters"
            );
        }
    }

    private void validateMessage(String message) {

        if (message == null || message.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Message cannot be empty"
            );
        }
    }
}