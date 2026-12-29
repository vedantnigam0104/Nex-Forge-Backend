package com.aiassistant.dto;

import java.util.List;

/** The stored timed transcript of a recording (GET /api/audio/{id}/transcript). */
public record TranscriptResponse(

        String documentId,

        String fileName,

        double durationSeconds,

        /* The original was a video file. */
        boolean hasVideo,

        /* The original file is still stored, so it can be played. */
        boolean hasMedia,

        /* 0 when speakers were not identified. */
        int speakerCount,

        List<TranscriptSegmentDto> segments

) {
}