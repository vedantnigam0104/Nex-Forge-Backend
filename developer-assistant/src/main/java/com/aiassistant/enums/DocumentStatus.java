package com.aiassistant.enums;

/**
 * PDFs are ready as soon as they are uploaded. Audio takes minutes to
 * transcribe, so it is PROCESSING until the transcript has been indexed.
 * Documents saved before audio support have no value stored, and are
 * treated as READY.
 */
public enum DocumentStatus {
    PROCESSING,
    READY,
    FAILED
}