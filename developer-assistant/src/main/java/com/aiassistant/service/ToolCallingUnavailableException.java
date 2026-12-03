package com.aiassistant.service;

/**
 * The tool model could not be used (not pulled, does not support tools,
 * returned nothing, ...). ChatService then answers without tools.
 */
public class ToolCallingUnavailableException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public ToolCallingUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}