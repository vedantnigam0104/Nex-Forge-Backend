
package com.aiassistant.enums;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public enum AssistantRole {

    GENERAL_DEVELOPER("general-developer.txt"),
    JAVA_TUTOR("java-tutor.txt"),
    CODE_REVIEWER("code-reviewer.txt"),
    DEBUGGING_ASSISTANT("debugging-assistant.txt");

    private final String promptFile;

    AssistantRole(String promptFile) {
        this.promptFile = promptFile;
    }

    public String getPromptFile() {
        return promptFile;
    }

    public static AssistantRole from(String role) {

        if (role == null || role.isBlank()) {
            return GENERAL_DEVELOPER;
        }

        try {
            return AssistantRole.valueOf(
                    role.trim()
                            .replace('-', '_')
                            .toUpperCase()
            );
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid assistant role: " + role
            );
        }
    }
}
