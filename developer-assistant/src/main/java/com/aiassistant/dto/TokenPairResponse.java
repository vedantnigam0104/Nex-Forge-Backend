package com.aiassistant.dto;

public record TokenPairResponse(
        String accessToken,
        String refreshToken,
        String tokenType,
        long expiresIn,
        AuthResponse.UserInfo user
) {}