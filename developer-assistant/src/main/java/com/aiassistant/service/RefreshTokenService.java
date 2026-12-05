
package com.aiassistant.service;

import com.aiassistant.entity.RefreshTokenEntity;
import com.aiassistant.entity.UserEntity;
import com.aiassistant.repository.RefreshTokenRepository;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.UUID;

@Service
public class RefreshTokenService {

    private static final long REFRESH_TOKEN_VALIDITY_DAYS = 30;

    private final RefreshTokenRepository repository;
    private final SecureRandom secureRandom = new SecureRandom();

    public RefreshTokenService(RefreshTokenRepository repository) {
        this.repository = repository;
    }

    /**
     * Contains the authenticated user and newly generated raw refresh token.
     */
    public record RotationResult(
            UserEntity user,
            String refreshToken
    ) {}

    /**
     * Result returned when initially issuing a refresh token.
     */
    public record IssuedRefreshToken(
            String rawToken,
            String familyId
    ) {}

    /**
     * Issues a new refresh token for a user.
     */
    @Transactional
    public IssuedRefreshToken issue(UserEntity user) {

        if (user == null || !user.isEnabled()) {
            throw unauthorized();
        }

        String rawToken = generateToken();
        String familyId = UUID.randomUUID().toString();

        RefreshTokenEntity entity = new RefreshTokenEntity(
                user,
                hash(rawToken),
                familyId,
                Instant.now().plus(
                        REFRESH_TOKEN_VALIDITY_DAYS,
                        ChronoUnit.DAYS
                )
        );

        repository.save(entity);

        return new IssuedRefreshToken(rawToken, familyId);
    }

    /**
     * Rotates an existing refresh token.
     *
     * The old token is revoked and a new token is issued
     * within the same token family.
     */
    @Transactional
    public RotationResult rotate(String rawToken) {

        if (rawToken == null || rawToken.isBlank()) {
            throw unauthorized();
        }

        String tokenHash = hash(rawToken);

        RefreshTokenEntity oldToken = repository
                .findByHashForUpdate(tokenHash)
                .orElseThrow(this::unauthorized);

        // Reuse of a revoked/rotated token.
        if (!oldToken.isActive()) {

            repository.revokeFamily(oldToken.getFamilyId());

            throw unauthorized();
        }

        // Disabled users cannot refresh their sessions.
        if (!oldToken.getUser().isEnabled()) {

            repository.revokeFamily(oldToken.getFamilyId());

            throw unauthorized();
        }

        // Expired tokens cannot be rotated.
        if (oldToken.getExpiresAt() == null
                || !oldToken.getExpiresAt().isAfter(Instant.now())) {

            oldToken.revoke(null);

            throw unauthorized();
        }

        String replacementToken = generateToken();
        String replacementHash = hash(replacementToken);

        // Revoke the old token and link it to the replacement hash.
        oldToken.revoke(replacementHash);

        // Store only the hash of the replacement token.
        RefreshTokenEntity replacementEntity = new RefreshTokenEntity(
                oldToken.getUser(),
                replacementHash,
                oldToken.getFamilyId(),
                Instant.now().plus(
                        REFRESH_TOKEN_VALIDITY_DAYS,
                        ChronoUnit.DAYS
                )
        );

        repository.save(replacementEntity);

        return new RotationResult(
                oldToken.getUser(),
                replacementToken
        );
    }

    /**
     * Revokes a single refresh token.
     */
    @Transactional
    public void revoke(String rawToken) {

        if (rawToken == null || rawToken.isBlank()) {
            return;
        }

        repository.findByHashForUpdate(hash(rawToken))
                .ifPresent(token -> {

                    if (token.isActive()) {
                        token.revoke(null);
                    }
                });
    }

    /**
     * Revokes every refresh token belonging to a user.
     * Useful for password changes, account security events,
     * and logout from all devices.
     */
    @Transactional
    public void revokeAll(String userId) {

        if (userId == null || userId.isBlank()) {
            return;
        }

        repository.revokeAllForUser(userId);
    }

    /**
     * Generates a cryptographically secure random token.
     */
    private String generateToken() {

        byte[] bytes = new byte[32];

        secureRandom.nextBytes(bytes);

        return Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(bytes);
    }

    /**
     * Hashes refresh tokens before storing them in the database.
     */
    private String hash(String token) {

        try {

            MessageDigest digest =
                    MessageDigest.getInstance("SHA-256");

            byte[] hashedBytes = digest.digest(
                    token.getBytes(StandardCharsets.UTF_8)
            );

            return Base64.getEncoder()
                    .encodeToString(hashedBytes);

        } catch (Exception ex) {

            throw new IllegalStateException(
                    "Unable to hash refresh token",
                    ex
            );
        }
    }

    /**
     * Returns a standard unauthorized exception.
     */
    private ResponseStatusException unauthorized() {

        return new ResponseStatusException(
                HttpStatus.UNAUTHORIZED,
                "Invalid or expired refresh token"
        );
    }
}
