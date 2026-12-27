package com.aiassistant.dto;

/**
 * One timed piece of a transcript.
 *
 * @param startSeconds when the segment starts, in seconds from the beginning
 * @param endSeconds   when the segment ends
 * @param text         what was said
 */
public record TranscriptSegmentDto(
        double startSeconds,
        double endSeconds,
        String text
) {
}