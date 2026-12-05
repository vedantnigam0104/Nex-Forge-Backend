
package com.aiassistant.controller;

import com.aiassistant.auth.CurrentUser;
import com.aiassistant.dto.*;
import com.aiassistant.service.AuthService;

import com.aiassistant.service.RefreshTokenService;
import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;

    private final RefreshTokenService refreshTokenService;

    private final CurrentUser currentUser;

    public AuthController(AuthService authService, RefreshTokenService refreshTokenService, CurrentUser currentUser) {
        this.authService = authService;
        this.refreshTokenService = refreshTokenService;
        this.currentUser = currentUser;
    }

    /**
     * Register a new user.
     */
    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public AuthResponse register(
            @Valid @RequestBody RegisterRequest request) {

        return authService.register(request);
    }

    /**
     * Login using email and password.
     */
    @PostMapping("/login")
    public AuthResponse login(
            @Valid @RequestBody LoginRequest request) {

        return authService.login(request);
    }

    /**
     * Login using Google Firebase authentication.
     */
    @PostMapping("/google")
    public AuthResponse googleLogin(
            @Valid @RequestBody GoogleLoginRequest request) {

        return authService.googleLogin(request);
    }

    /**
     * Exchange a refresh token for a new access token
     * and a rotated refresh token.
     */
    @PostMapping("/refresh")
    public TokenPairResponse refresh(
            @Valid @RequestBody RefreshRequest request) {

        return authService.refresh(request.refreshToken());
    }

    /**
     * Logout by revoking the supplied refresh token.
     */
    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(
            @Valid @RequestBody RefreshRequest request) {

        authService.logout(request.refreshToken());
    }
    @PostMapping("/logout-all")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logoutAll() {

        refreshTokenService.revokeAll(currentUser.id());
    }
}
