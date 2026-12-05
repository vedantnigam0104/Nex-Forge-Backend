package com.aiassistant.service;

import com.aiassistant.dto.HistoryMessageDto;
import com.aiassistant.entity.*;
import com.aiassistant.repository.*;

import dev.langchain4j.data.message.*;

import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;

@Service
public class ChatHistoryService {

    private final ConversationRepository conversationRepository;
    private final ChatMessageRepository messageRepository;
    private final UserRepository userRepository;

    public ChatHistoryService(
            ConversationRepository conversationRepository,
            ChatMessageRepository messageRepository,
            UserRepository userRepository) {

        this.conversationRepository = conversationRepository;
        this.messageRepository = messageRepository;
        this.userRepository = userRepository;
    }


    @Transactional
    public List<ChatMessage> loadRecent(
            String chatId,
            String userId,
            int limit) {

        // Create the conversation if this is the first message.
        getOrCreate(chatId, userId);

        List<ChatMessageEntity> rows =
                messageRepository.findRecent(
                        chatId,
                        PageRequest.of(0, limit)
                );

        List<ChatMessage> messages = new ArrayList<>();

        for (int i = rows.size() - 1; i >= 0; i--) {
            messages.add(toChatMessage(rows.get(i)));
        }

        return messages;
    }


    @Transactional
    public List<ChatMessage> seed(
            String chatId,
            String userId,
            List<HistoryMessageDto> history,
            int limit) {

        ConversationEntity conversation =
                getOrCreate(chatId, userId);

        if (messageRepository.existsByConversation_Id(chatId)) {
            return List.of();
        }

        List<ChatMessage> seeded = new ArrayList<>();

        int from = Math.max(0, history.size() - limit);

        for (HistoryMessageDto item : history.subList(from, history.size())) {

            if (item == null ||
                    item.content() == null ||
                    item.content().isBlank()) {
                continue;
            }

            MessageRole role = toRole(item.role());

            // Never allow a client to seed arbitrary system messages.
            if (role == null) {
                continue;
            }

            messageRepository.save(
                    new ChatMessageEntity(
                            conversation,
                            role,
                            item.content()
                    )
            );

            seeded.add(toChatMessage(role, item.content()));
        }

        return seeded;
    }

    @Transactional
    public void saveExchange(
            String chatId,
            String userId,
            String userText,
            String assistantText) {

        ConversationEntity conversation =
                getOrCreate(chatId, userId);

        conversation.touch();

        messageRepository.save(
                new ChatMessageEntity(
                        conversation,
                        MessageRole.USER,
                        userText
                )
        );

        messageRepository.save(
                new ChatMessageEntity(
                        conversation,
                        MessageRole.ASSISTANT,
                        assistantText
                )
        );
    }

    @Transactional
    public void clear(String chatId, String userId) {

        ConversationEntity conversation =
                requireConversation(chatId, userId);

        messageRepository.deleteAllByChatId(chatId);

        conversationRepository.delete(conversation);
    }

    private ConversationEntity getOrCreate(
            String chatId,
            String userId) {

        return conversationRepository
                .findByIdAndOwner_Id(chatId, userId)
                .orElseGet(() -> {

                    // If the ID exists under another user, never take it over.
                    if (conversationRepository.existsById(chatId)) {
                        throw new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Conversation not found"
                        );
                    }

                    UserEntity owner = userRepository.findByIdAndEnabledTrue(userId)
                            .orElseThrow(() -> new ResponseStatusException(
                                    HttpStatus.UNAUTHORIZED,
                                    "User account is unavailable"
                            ));

                    return conversationRepository.save(
                            new ConversationEntity(chatId, owner)
                    );
                });
    }

    private ConversationEntity requireConversation(
            String chatId,
            String userId) {

        return conversationRepository
                .findByIdAndOwner_Id(chatId, userId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Conversation not found"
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

    private ChatMessage toChatMessage(
            MessageRole role,
            String content) {

        return role == MessageRole.USER
                ? UserMessage.from(content)
                : AiMessage.from(content);
    }
}