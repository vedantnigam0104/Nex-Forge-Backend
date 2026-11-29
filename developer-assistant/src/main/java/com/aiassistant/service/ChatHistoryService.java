package com.aiassistant.service;

import com.aiassistant.dto.HistoryMessageDto;
import com.aiassistant.entity.ChatMessageEntity;
import com.aiassistant.entity.ConversationEntity;
import com.aiassistant.entity.MessageRole;
import com.aiassistant.repository.ChatMessageRepository;
import com.aiassistant.repository.ConversationRepository;

import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.UserMessage;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

/**
 * Stores chat conversations in PostgreSQL. Every method is its own short
 * transaction, so no database connection is held while the model is
 * generating a reply.
 */
@Service
public class ChatHistoryService {

    private final ConversationRepository conversationRepository;

    private final ChatMessageRepository messageRepository;

    public ChatHistoryService(
            ConversationRepository conversationRepository,
            ChatMessageRepository messageRepository) {

        this.conversationRepository = conversationRepository;
        this.messageRepository = messageRepository;
    }

    // The latest messages of a conversation, oldest first
    @Transactional(readOnly = true)
    public List<ChatMessage> loadRecent(String chatId, int limit) {

        List<ChatMessageEntity> rows = messageRepository.findRecent(
                chatId,
                PageRequest.of(0, limit)
        );

        List<ChatMessage> messages = new ArrayList<>(rows.size());

        for (int i = rows.size() - 1; i >= 0; i--) {
            messages.add(toChatMessage(rows.get(i)));
        }

        return messages;
    }

    // Saves history sent by the client into an empty conversation
    @Transactional
    public List<ChatMessage> seed(
            String chatId,
            List<HistoryMessageDto> history,
            int limit) {

        ConversationEntity conversation = getOrCreate(chatId);

        List<ChatMessage> seeded = new ArrayList<>();

        int from = Math.max(0, history.size() - limit);

        for (HistoryMessageDto item : history.subList(from, history.size())) {

            if (item == null
                    || item.content() == null
                    || item.content().isBlank()) {
                continue;
            }

            MessageRole role = toRole(item.role());

            if (role == null) {
                continue;
            }

            messageRepository.save(
                    new ChatMessageEntity(conversation, role, item.content())
            );

            seeded.add(toChatMessage(role, item.content()));
        }

        return seeded;
    }

    // Saves one question and its answer
    @Transactional
    public void saveExchange(
            String chatId,
            String userText,
            String assistantText) {

        ConversationEntity conversation = getOrCreate(chatId);

        conversation.touch();

        messageRepository.save(
                new ChatMessageEntity(conversation, MessageRole.USER, userText)
        );

        messageRepository.save(
                new ChatMessageEntity(
                        conversation,
                        MessageRole.ASSISTANT,
                        assistantText
                )
        );
    }

    // Deletes a conversation and all of its messages
    @Transactional
    public void clear(String chatId) {

        messageRepository.deleteAllByChatId(chatId);

        conversationRepository.deleteById(chatId);
    }

    private ConversationEntity getOrCreate(String chatId) {

        return conversationRepository.findById(chatId)
                .orElseGet(() -> conversationRepository.save(
                        new ConversationEntity(chatId)
                ));
    }

    private MessageRole toRole(String role) {

        if ("user".equalsIgnoreCase(role)) {
            return MessageRole.USER;
        }

        if ("assistant".equalsIgnoreCase(role)) {
            return MessageRole.ASSISTANT;
        }

        return null;
    }

    private ChatMessage toChatMessage(ChatMessageEntity entity) {
        return toChatMessage(entity.getRole(), entity.getContent());
    }

    private ChatMessage toChatMessage(MessageRole role, String content) {

        return role == MessageRole.USER
                ? UserMessage.from(content)
                : AiMessage.from(content);
    }
}