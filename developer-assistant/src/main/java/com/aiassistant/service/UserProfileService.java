package com.aiassistant.service;

import com.aiassistant.auth.JwtService;
import com.aiassistant.dto.AuthResponse;
import com.aiassistant.dto.ChangePasswordRequest;
import com.aiassistant.entity.UserAvatarEntity;
import com.aiassistant.entity.UserEntity;
import com.aiassistant.repository.UserAvatarRepository;
import com.aiassistant.repository.UserRepository;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseToken;

import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.Base64;

/**
 * Profile features: display name, avatar and password.
 *
 * Validation failures use 400 on purpose. The frontend treats 401/403 as
 * "my access token expired" and retries after a refresh, which is not what
 * should happen for a wrong password.
 */
@Service
public class UserProfileService {

    private static final int MAX_NAME_LENGTH = 100;

    private static final int MAX_AVATAR_BYTES = 256 * 1024;

    private static final String DATA_URL_PREFIX = "data:image/";

    private static final String BASE64_MARKER = ";base64,";

    /** A Google sign-in older than this cannot be used to set a password. */
    private static final long GOOGLE_REAUTH_WINDOW_SECONDS = 300;

    private final UserRepository userRepository;
    private final UserAvatarRepository avatarRepository;
    private final PasswordEncoder passwordEncoder;
    private final RefreshTokenService refreshTokenService;
    private final JwtService jwtService;

    public UserProfileService(
            UserRepository userRepository,
            UserAvatarRepository avatarRepository,
            PasswordEncoder passwordEncoder,
            RefreshTokenService refreshTokenService,
            JwtService jwtService) {

        this.userRepository = userRepository;
        this.avatarRepository = avatarRepository;
        this.passwordEncoder = passwordEncoder;
        this.refreshTokenService = refreshTokenService;
        this.jwtService = jwtService;
    }

    // =========================================================
    // READ
    // =========================================================

    /**
     * The user as the frontend sees it. Also used by AuthService so that
     * login, refresh and profile responses always have the same shape.
     */
    @Transactional(readOnly = true)
    public AuthResponse.UserInfo toInfo(UserEntity user) {

        String customAvatar = avatarRepository
                .findById(user.getId())
                .map(UserAvatarEntity::getDataUrl)
                .orElse(null);

        String avatarUrl = customAvatar != null
                ? customAvatar
                : user.getGoogleAvatarUrl();

        return new AuthResponse.UserInfo(
                user.getId(),
                user.getName(),
                user.getEmail(),
                user.getRole().name(),
                avatarUrl,
                customAvatar != null,
                hasPassword(user),
                user.getFirebaseUid() != null,
                user.getCreatedAt().toString()
        );
    }

    @Transactional(readOnly = true)
    public AuthResponse.UserInfo getProfile(String userId) {
        return toInfo(loadUser(userId));
    }

    // =========================================================
    // DISPLAY NAME
    // =========================================================

    @Transactional
    public AuthResponse.UserInfo updateName(String userId, String rawName) {

        String name = rawName == null ? "" : rawName.trim();

        if (name.isEmpty()) {
            throw badRequest("Name cannot be empty");
        }

        if (name.length() > MAX_NAME_LENGTH) {
            throw badRequest(
                    "Name must be " + MAX_NAME_LENGTH + " characters or fewer"
            );
        }

        UserEntity user = loadUser(userId);

        user.rename(name);

        return toInfo(userRepository.save(user));
    }

    // =========================================================
    // AVATAR
    // =========================================================

    @Transactional
    public AuthResponse.UserInfo updateAvatar(String userId, String dataUrl) {

        UserEntity user = loadUser(userId);

        String validated = validateAvatar(dataUrl);

        UserAvatarEntity avatar = avatarRepository
                .findById(userId)
                .orElse(null);

        if (avatar == null) {
            avatarRepository.save(new UserAvatarEntity(userId, validated));
        } else {
            avatar.replace(validated);
            avatarRepository.save(avatar);
        }

        return toInfo(user);
    }

    /**
     * Removes the uploaded avatar. The user falls back to their Google photo
     * (if they have one) or to the default avatar.
     */
    @Transactional
    public AuthResponse.UserInfo removeAvatar(String userId) {

        UserEntity user = loadUser(userId);

        if (avatarRepository.existsById(userId)) {
            avatarRepository.deleteById(userId);
        }

        return toInfo(user);
    }

    /**
     * Accepts only real PNG / JPEG / WebP images of a sensible size.
     * SVG is rejected on purpose (it can carry scripts).
     */
    private String validateAvatar(String dataUrl) {

        if (dataUrl == null || !dataUrl.startsWith(DATA_URL_PREFIX)) {
            throw badRequest("Avatar must be a PNG, JPEG or WebP image");
        }

        int markerIndex = dataUrl.indexOf(BASE64_MARKER);

        if (markerIndex < 0) {
            throw badRequest("Avatar must be a PNG, JPEG or WebP image");
        }

        String type = dataUrl.substring(DATA_URL_PREFIX.length(), markerIndex);

        if (!type.equals("png") && !type.equals("jpeg") && !type.equals("webp")) {
            throw badRequest("Avatar must be a PNG, JPEG or WebP image");
        }

        String base64 = dataUrl.substring(markerIndex + BASE64_MARKER.length());

        byte[] bytes;

        try {
            bytes = Base64.getDecoder().decode(base64);
        } catch (IllegalArgumentException ex) {
            throw badRequest("Avatar image is corrupted");
        }

        if (bytes.length == 0 || bytes.length > MAX_AVATAR_BYTES) {
            throw badRequest("Avatar image must be smaller than 256 KB");
        }

        if (!hasMatchingSignature(type, bytes)) {
            throw badRequest("Avatar image is corrupted");
        }

        return DATA_URL_PREFIX + type + BASE64_MARKER + base64;
    }

    private boolean hasMatchingSignature(String type, byte[] b) {

        return switch (type) {

            case "png" -> b.length > 8
                    && (b[0] & 0xFF) == 0x89
                    && b[1] == 'P'
                    && b[2] == 'N'
                    && b[3] == 'G';

            case "jpeg" -> b.length > 3
                    && (b[0] & 0xFF) == 0xFF
                    && (b[1] & 0xFF) == 0xD8
                    && (b[2] & 0xFF) == 0xFF;

            case "webp" -> b.length > 12
                    && b[0] == 'R'
                    && b[1] == 'I'
                    && b[2] == 'F'
                    && b[3] == 'F'
                    && b[8] == 'W'
                    && b[9] == 'E'
                    && b[10] == 'B'
                    && b[11] == 'P';

            default -> false;
        };
    }

    // =========================================================
    // PASSWORD
    // =========================================================

    /**
     * Changes (or, for Google-only accounts, sets) the password.
     *
     * Every refresh token is revoked so other devices are signed out, and a
     * fresh token pair is returned so this device stays signed in.
     */
    @Transactional
    public AuthResponse changePassword(
            String userId,
            ChangePasswordRequest request) {

        UserEntity user = loadUser(userId);

        if (hasPassword(user)) {

            String current = request.currentPassword();

            if (current == null
                    || current.isEmpty()
                    || !passwordEncoder.matches(current, user.getPasswordHash())) {

                throw badRequest("Current password is incorrect");
            }

            if (passwordEncoder.matches(
                    request.newPassword(),
                    user.getPasswordHash())) {

                throw badRequest(
                        "New password must be different from your current password"
                );
            }

        } else {

            confirmWithGoogle(user, request.idToken());
        }

        user.updatePasswordHash(
                passwordEncoder.encode(request.newPassword())
        );

        userRepository.save(user);

        // Revoke first, then issue, so the new token is not revoked as well.
        refreshTokenService.revokeAll(userId);

        RefreshTokenService.IssuedRefreshToken issued =
                refreshTokenService.issue(user);

        return new AuthResponse(
                jwtService.generateToken(user),
                issued.rawToken(),
                "Bearer",
                jwtService.getExpirationMs() / 1000,
                toInfo(user)
        );
    }

    /**
     * A Google-only account has no password to check, so a recent Google
     * sign-in for the same Google identity is required instead.
     */
    private void confirmWithGoogle(UserEntity user, String idToken) {

        if (idToken == null || idToken.isBlank()) {
            throw badRequest("Confirm with Google to set a password");
        }

        try {

            FirebaseToken decoded = FirebaseAuth.getInstance()
                    .verifyIdToken(idToken, true);

            if (user.getFirebaseUid() == null
                    || !user.getFirebaseUid().equals(decoded.getUid())) {

                throw badRequest(
                        "That Google account does not match your profile"
                );
            }

            Object authTime = decoded.getClaims().get("auth_time");

            long signedInAt = authTime instanceof Number number
                    ? number.longValue()
                    : 0L;

            long age = Instant.now().getEpochSecond() - signedInAt;

            if (age > GOOGLE_REAUTH_WINDOW_SECONDS) {
                throw badRequest("Please confirm with Google again");
            }

        } catch (ResponseStatusException ex) {

            throw ex;

        } catch (Exception ex) {

            throw badRequest("Google confirmation failed. Please try again.");
        }
    }

    // =========================================================
    // HELPERS
    // =========================================================

    private UserEntity loadUser(String userId) {

        return userRepository
                .findByIdAndEnabledTrue(userId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.UNAUTHORIZED,
                        "User account is unavailable"
                ));
    }

    private boolean hasPassword(UserEntity user) {

        return user.getPasswordHash() != null
                && !user.getPasswordHash().isBlank();
    }

    private ResponseStatusException badRequest(String message) {

        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}