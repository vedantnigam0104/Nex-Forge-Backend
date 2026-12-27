package com.aiassistant.dto;

import java.util.List;

public record AudioStatusResponse(

        /* app.whisper.enabled */
        boolean enabled,

        /* true when the Whisper server answered */
        boolean online,

        String language,

        int maxFileMb,

        List<String> supportedFormats,

        /* A hint for the user when the engine is not usable. */
        String message

) {
}