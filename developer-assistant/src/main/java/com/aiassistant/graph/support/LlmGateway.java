package com.aiassistant.graph.support;

import com.aiassistant.graph.HistoryItem;

import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatModel;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;

/**
 * Calls the plain chat model and converts between graph state and
 * LangChain4j messages.
 */
@Component
public class LlmGateway {

    private static final Logger log = LoggerFactory.getLogger(LlmGateway.class);

    private final ChatModel chatModel;

    public LlmGateway(ChatModel chatModel) {
        this.chatModel = chatModel;
    }

    public String generate(
            String systemPrompt,
            List<HistoryItem> memory,
            String userContent) {

        List<ChatMessage> messages = new ArrayList<>();

        messages.add(SystemMessage.from(systemPrompt));
        messages.addAll(toMessages(memory));
        messages.add(UserMessage.from(userContent));

        try {
            String text = chatModel
                    .chat(messages)
                    .aiMessage()
                    .text();

            // An empty text is returned as is: the validation node decides
            return text == null ? "" : text;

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

    public static List<ChatMessage> toMessages(List<HistoryItem> items) {

        List<ChatMessage> messages = new ArrayList<>();

        for (HistoryItem item : items) {
            messages.add("user".equalsIgnoreCase(item.role())
                    ? UserMessage.from(item.content())
                    : AiMessage.from(item.content()));
        }

        return messages;
    }

    public static List<HistoryItem> toItems(List<ChatMessage> messages) {

        List<HistoryItem> items = new ArrayList<>();

        for (ChatMessage message : messages) {

            if (message instanceof UserMessage user) {
                items.add(new HistoryItem("user", user.singleText()));
            } else if (message instanceof AiMessage ai) {
                items.add(new HistoryItem("assistant", ai.text()));
            }
        }

        return items;
    }
}