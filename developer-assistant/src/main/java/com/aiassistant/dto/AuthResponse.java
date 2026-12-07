package com.aiassistant.dto;

public record AuthResponse(
        String accessToken,
        String refreshToken,
        String tokenType,
        long expiresIn,
        UserInfo user
) {

    /**
     * The signed-in user as the frontend sees it.
     *
     * @param avatarUrl       uploaded avatar (data URL) or the Google photo, or null for the default avatar
     * @param hasCustomAvatar true when the user uploaded their own picture
     * @param hasPassword     false for accounts that only ever signed in with Google
     * @param googleLinked    true when the account is linked to a Google identity
     * @param createdAt       ISO-8601 timestamp of account creation
     */
    public record UserInfo(
            String id,
            String name,
            String email,
            String role,
            String avatarUrl,
            boolean hasCustomAvatar,
            boolean hasPassword,
            boolean googleLinked,
            String createdAt
    ) {}
}