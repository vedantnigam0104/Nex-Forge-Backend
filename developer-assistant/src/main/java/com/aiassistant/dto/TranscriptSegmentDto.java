package com.aiassistant.dto;

/**
 * One timed piece of a transcript.
 *
 * @param startSeconds when the segment starts, in seconds from the beginning
 * @param endSeconds   when the segment ends
 * @param text         what was said
 * @param speaker      1, 2, 3... when speakers were identified, otherwise null
 */
public record TranscriptSegmentDto(
        double startSeconds,
        double endSeconds,
        String text,
        Integer speaker
) {

    // Backward-compatible constructor: no speaker information
    public TranscriptSegmentDto(
            double startSeconds,
            double endSeconds,
            String text) {

        this(startSeconds, endSeconds, text, null);
    }
}