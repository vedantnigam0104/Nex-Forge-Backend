package com.aiassistant.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * @param dataUrl a PNG, JPEG or WebP image as "data:image/...;base64,...".
 *                The frontend sends a 256x256 JPEG (a few tens of KB).
 */
public record UpdateAvatarRequest(

        @NotBlank
        @Size(max = 400_000)
        String dataUrl
) {}