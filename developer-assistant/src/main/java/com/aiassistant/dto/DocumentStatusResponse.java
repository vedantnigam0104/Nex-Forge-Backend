package com.aiassistant.dto;

public record DocumentStatusResponse(

        String documentId,

        String fileName,

        /* PDF or AUDIO */
        String sourceType,

        /* PROCESSING, READY or FAILED */
        String status,

        /*
         * While PROCESSING: QUEUED, TRANSCRIBING or INDEXING.
         * Otherwise null.
         */
        String stage,

        /* Length of the recording, for audio. */
        Double durationSeconds,

        int characterCount,

        /* Number of searchable chunks (0 until READY). */
        long chunkCount,

        /* Why it failed, when status is FAILED. */
        String errorMessage,

        /* The original was a video file. */
        boolean hasVideo,

        /* The original file is stored and can be played back. */
        boolean hasMedia

) {
}