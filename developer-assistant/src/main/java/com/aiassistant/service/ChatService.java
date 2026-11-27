package com.aiassistant.service;

import com.aiassistant.dto.ChatResponseDto;
import com.aiassistant.dto.HistoryMessageDto;

import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.memory.ChatMemory;
import dev.langchain4j.memory.chat.MessageWindowChatMemory;
import dev.langchain4j.model.chat.ChatModel;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class ChatService {

    private static final Logger log =
            LoggerFactory.getLogger(ChatService.class);

    private static final int MAX_MESSAGES = 20;

    private final ChatModel chatModel;

    private final PromptService promptService;

    // Separate memory for each conversation
    private final ConcurrentHashMap<String, ChatMemory> chatMemories =
            new ConcurrentHashMap<>();

    public ChatService(
            ChatModel chatModel,
            PromptService promptService) {

        this.chatModel = chatModel;
        this.promptService = promptService;
    }

    public ChatResponseDto chat(
            String chatId,
            String message) {

        return chat(
                chatId,
                message,
                null,
                null,
                null,
                null
        );
    }

    public ChatResponseDto chat(
            String chatId,
            String message,
            String role,
            String programmingLanguage,
            String experienceLevel,
            String responseStyle) {

        return chat(
                chatId,
                message,
                role,
                programmingLanguage,
                experienceLevel,
                responseStyle,
                null,
                null
        );
    }

    public ChatResponseDto chat(
            String chatId,
            String message,
            String role,
            String programmingLanguage,
            String experienceLevel,
            String responseStyle,
            Boolean memoryEnabled,
            List<HistoryMessageDto> history) {

        if (chatId == null || chatId.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Chat ID cannot be empty"
            );
        }

        if (message == null || message.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Message cannot be empty"
            );
        }

        boolean useMemory = memoryEnabled == null || memoryEnabled;

        // Memory off: every reply is generated from the current message only
        if (!useMemory) {

            List<ChatMessage> messages = new ArrayList<>();

            messages.add(SystemMessage.from(
                    promptService.buildSystemPrompt(
                            role,
                            programmingLanguage,
                            experienceLevel,
                            responseStyle,
                            false
                    )
            ));
            messages.add(UserMessage.from(message));

            return new ChatResponseDto(chatId, generate(messages));
        }

        // Get existing memory or create a new one
        ChatMemory memory = chatMemories.computeIfAbsent(
                chatId,
                id -> MessageWindowChatMemory.builder()
                        .id(id)
                        .maxMessages(MAX_MESSAGES)
                        .build()
        );

        synchronized (memory) {

            // Restore context sent by the client (backend restart, regenerate)
            if (memory.messages().isEmpty()) {
                seedMemory(memory, history);
            }

            // Check whether previous conversation exists
            boolean hasHistory = !memory.messages().isEmpty();

            // Generate system prompt dynamically
            String systemPrompt =
                    promptService.buildSystemPrompt(
                            role,
                            programmingLanguage,
                            experienceLevel,
                            responseStyle,
                            hasHistory
                    );

            UserMessage userMessage = UserMessage.from(message);

            // Prepare messages for LLM
            List<ChatMessage> messages = new ArrayList<>();

            messages.add(SystemMessage.from(systemPrompt));
            messages.addAll(memory.messages());
            messages.add(userMessage);

            // Generate AI response
            String aiResponse = generate(messages);

            // Only a successful exchange is stored in memory
            memory.add(userMessage);
            memory.add(AiMessage.from(aiResponse));

            return new ChatResponseDto(chatId, aiResponse);
        }
    }

    // Clear conversation
    public void clearChat(String chatId) {

        ChatMemory memory = chatMemories.remove(chatId);

        if (memory != null) {
            memory.clear();
        }
    }

    private String generate(List<ChatMessage> messages) {

        try {
            String text = chatModel
                    .chat(messages)
                    .aiMessage()
                    .text();

            if (text == null || text.isBlank()) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_GATEWAY,
                        "The model returned an empty response"
                );
            }

            return text;

        } catch (ResponseStatusException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            log.error("Chat model call failed", ex);

            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "The AI model is unavailable. Make sure Ollama is "
                            + "running and the model is pulled.",
                    ex
            );
        }
    }

    private void seedMemory(
            ChatMemory memory,
            List<HistoryMessageDto> history) {

        if (history == null || history.isEmpty()) {
            return;
        }

        int from = Math.max(0, history.size() - MAX_MESSAGES);

        for (HistoryMessageDto item : history.subList(from, history.size())) {

            if (item == null
                    || item.content() == null
                    || item.content().isBlank()) {
                continue;
            }

            if ("user".equalsIgnoreCase(item.role())) {
                memory.add(UserMessage.from(item.content()));
            } else if ("assistant".equalsIgnoreCase(item.role())) {
                memory.add(AiMessage.from(item.content()));
            }
        }
    }
}
