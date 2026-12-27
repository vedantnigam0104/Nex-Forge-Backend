package com.aiassistant.dto;

import java.util.List;

public record TranscriptionResponse(

        String fileName,

        String language,

        double durationSeconds,

        int segmentCount,

        int characterCount,

        /* The whole transcript as plain text. */
        String text,

        List<TranscriptSegmentDto> segments

) {
}