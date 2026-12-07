package com.aiassistant.controller;

import com.aiassistant.auth.CurrentUser;
import com.aiassistant.dto.AuthResponse;
import com.aiassistant.dto.ChangePasswordRequest;
import com.aiassistant.dto.UpdateAvatarRequest;
import com.aiassistant.dto.UpdateProfileRequest;
import com.aiassistant.service.UserProfileService;

import jakarta.validation.Valid;

import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The signed-in user's own profile.
 * Everything under /api is already authenticated by SecurityConfig, and the
 * user id always comes from the JWT, never from the request.
 */
@RestController
@RequestMapping("/api/users/me")
public class UserController {

    private final UserProfileService profileService;
    private final CurrentUser currentUser;

    public UserController(
            UserProfileService profileService,
            CurrentUser currentUser) {

        this.profileService = profileService;
        this.currentUser = currentUser;
    }

    /** Current profile (name, avatar, which sign-in methods are set up). */
    @GetMapping
    public AuthResponse.UserInfo me() {

        return profileService.getProfile(currentUser.id());
    }

    /** Update the display name. */
    @PutMapping
    public AuthResponse.UserInfo updateProfile(
            @Valid @RequestBody UpdateProfileRequest request) {

        return profileService.updateName(currentUser.id(), request.name());
    }

    /**
     * Change the password (or set one for a Google-only account).
     * Returns new tokens: every other session is signed out.
     */
    @PutMapping("/password")
    public AuthResponse changePassword(
            @Valid @RequestBody ChangePasswordRequest request) {

        return profileService.changePassword(currentUser.id(), request);
    }

    /** Upload or replace the avatar. */
    @PutMapping("/avatar")
    public AuthResponse.UserInfo updateAvatar(
            @Valid @RequestBody UpdateAvatarRequest request) {

        return profileService.updateAvatar(currentUser.id(), request.dataUrl());
    }

    /** Remove the uploaded avatar (falls back to Google photo or default). */
    @DeleteMapping("/avatar")
    public AuthResponse.UserInfo removeAvatar() {

        return profileService.removeAvatar(currentUser.id());
    }
}