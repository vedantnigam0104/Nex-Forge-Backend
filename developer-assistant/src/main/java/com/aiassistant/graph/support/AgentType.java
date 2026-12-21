package com.aiassistant.graph.support;

/**
 * The specialist agents the supervisor can hand a question to.
 * The role id selects the matching system prompt of PromptService.
 */
public enum AgentType {

    GENERAL("general-developer", "General answer"),
    TUTOR("java-tutor", "Java tutor"),
    DEBUGGER("debugging-assistant", "Debugging"),
    REVIEWER("code-reviewer", "Code review");

    private final String roleId;

    private final String title;

    AgentType(String roleId, String title) {
        this.roleId = roleId;
        this.title = title;
    }

    public String roleId() {
        return roleId;
    }

    public String title() {
        return title;
    }
}