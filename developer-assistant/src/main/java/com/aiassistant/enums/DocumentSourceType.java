package com.aiassistant.enums;

/**
 * Where a document's text came from. Documents saved before audio support
 * have no value stored, and are treated as PDF.
 */
public enum DocumentSourceType {
    PDF,
    AUDIO
}