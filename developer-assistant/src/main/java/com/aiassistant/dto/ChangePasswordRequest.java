package com.aiassistant.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Accounts that have a password must send {@code currentPassword}.
 * Accounts that only ever used Google sign-in have no password yet, so they
 * prove it is really them by sending a fresh Firebase {@code idToken} instead.
 */
public record ChangePasswordRequest(

        @Size(max = 200)
        String currentPassword,

        String idToken,

        @NotBlank
        @Size(min = 8, max = 72)
        String newPassword
) {}