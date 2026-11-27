
package com.aiassistant.service;

import com.aiassistant.enums.AssistantRole;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

@Service
public class PromptService {

    public String buildSystemPrompt(
            String role,
            String programmingLanguage,
            String experienceLevel,
            String responseStyle,
            boolean hasConversationHistory) {

        // Resolve the assistant role
        AssistantRole assistantRole = AssistantRole.from(role);

        // Load common instructions
        String commonPrompt = loadPrompt(
                "prompts/common-system.txt"
        );

        // Load role-specific instructions
        String rolePrompt = loadPrompt(
                "prompts/" +
                        assistantRole.getPromptFile()
        );

        // Replace dynamic variables
        commonPrompt = commonPrompt
                .replace(
                        "${programmingLanguage}",
                        preference(programmingLanguage, "Java")
                )
                .replace(
                        "${experienceLevel}",
                        preference(experienceLevel, "Intermediate")
                )
                .replace(
                        "${responseStyle}",
                        preference(responseStyle, "Concise")
                );

        // Context-aware instructions
        String contextInstructions = hasConversationHistory
                ? """
                  Conversation context:

                  - Previous conversation messages are available.
                  - Use relevant previous messages to understand
                    follow-up questions.
                  - Maintain continuity with the conversation.
                  - Do not ask the user to repeat information
                    already available in the conversation.
                  - Do not assume unrelated previous topics
                    are relevant to the current question.
                  """
                : """
                  Conversation context:

                  - This is the beginning of the conversation.
                  - Answer the current question independently.
                  """;

        return commonPrompt
                + "\n\n"
                + rolePrompt
                + "\n\n"
                + contextInstructions;
    }

    private String loadPrompt(String filePath) {

        try {
            ClassPathResource resource =
                    new ClassPathResource(filePath);

            try (var inputStream = resource.getInputStream()) {
                return new String(
                        inputStream.readAllBytes(),
                        StandardCharsets.UTF_8
                );
            }

        } catch (IOException ex) {
            throw new IllegalStateException(
                    "Unable to load prompt file: " + filePath,
                    ex
            );
        }
    }

    private String preference(
            String value,
            String defaultValue) {

        if (value == null || value.isBlank()) {
            return defaultValue;
        }

        String cleaned = value.trim();

        if (cleaned.length() > 50 ||
                cleaned.contains("\n") ||
                cleaned.contains("\r")) {

            throw new IllegalArgumentException(
                    "Invalid prompt preference"
            );
        }

        return cleaned;
    }
}
