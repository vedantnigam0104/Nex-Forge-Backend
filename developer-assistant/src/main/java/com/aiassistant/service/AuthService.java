package com.aiassistant.service;

import com.aiassistant.dto.*;
import com.aiassistant.auth.JwtService;
import com.aiassistant.entity.UserEntity;
import com.aiassistant.repository.UserRepository;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseToken;

import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;
    private final RefreshTokenService refreshTokenService;
    private final UserProfileService userProfileService;

    public AuthService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            AuthenticationManager authenticationManager,
            JwtService jwtService,
            RefreshTokenService refreshTokenService,
            UserProfileService userProfileService) {

        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.authenticationManager = authenticationManager;
        this.jwtService = jwtService;
        this.refreshTokenService = refreshTokenService;
        this.userProfileService = userProfileService;
    }

    /**
     * Register a new email/password user.
     */
    @Transactional
    public AuthResponse register(RegisterRequest request) {

        String email = normalizeEmail(request.email());

        if (userRepository.existsByEmail(email)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Email is already registered"
            );
        }

        UserEntity user = new UserEntity(
                request.name().trim(),
                email,
                passwordEncoder.encode(request.password())
        );

        user = userRepository.save(user);

        return createAuthResponse(user);
    }

    /**
     * Authenticate an existing email/password user.
     */
    @Transactional
    public AuthResponse login(LoginRequest request) {

        String email = normalizeEmail(request.email());

        try {

            authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(
                            email,
                            request.password()
                    )
            );

        } catch (AuthenticationException ex) {

            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "Invalid email or password"
            );
        }

        UserEntity user = userRepository
                .findByEmail(email)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.UNAUTHORIZED,
                        "Invalid email or password"
                ));

        if (!user.isEnabled()) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Account is disabled"
            );
        }

        return createAuthResponse(user);
    }

    /**
     * Authenticate using a Firebase Google ID token.
     */
    @Transactional
    public AuthResponse googleLogin(GoogleLoginRequest request) {

        try {

            FirebaseToken decodedToken =
                    FirebaseAuth.getInstance()
                            .verifyIdToken(request.idToken(), true);

            String firebaseUid = decodedToken.getUid();
            String email = decodedToken.getEmail();

            boolean emailVerified = Boolean.TRUE.equals(
                    decodedToken.getClaims().get("email_verified")
            );

            if (email == null || !emailVerified) {
                throw new ResponseStatusException(
                        HttpStatus.UNAUTHORIZED,
                        "Google email is not verified"
                );
            }

            email = normalizeEmail(email);

            String finalEmail = email;

            UserEntity user = userRepository
                    .findByFirebaseUid(firebaseUid)
                    .orElseGet(() -> linkOrCreateGoogleUser(
                            firebaseUid,
                            finalEmail,
                            decodedToken.getName()
                    ));

            if (!user.isEnabled()) {
                throw new ResponseStatusException(
                        HttpStatus.FORBIDDEN,
                        "Account is disabled"
                );
            }

            // Keep the Google profile photo up to date.
            user = syncGoogleAvatar(user, decodedToken.getPicture());

            return createAuthResponse(user);

        } catch (ResponseStatusException ex) {

            throw ex;

        } catch (Exception ex) {

            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "Invalid or expired Firebase ID token"
            );
        }
    }

    /**
     * Link an existing email account with Google,
     * or create a new Google account.
     */
    private UserEntity linkOrCreateGoogleUser(
            String firebaseUid,
            String email,
            String displayName) {

        UserEntity user = userRepository.findByEmail(email)
                .orElseGet(() -> new UserEntity(
                        displayName == null || displayName.isBlank()
                                ? email.substring(0, email.indexOf('@'))
                                : displayName,
                        email,
                        null
                ));

        if (!user.isEnabled()) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Account is disabled"
            );
        }

        if (user.getFirebaseUid() != null
                && !user.getFirebaseUid().equals(firebaseUid)) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "This account is linked to another Google identity"
            );
        }

        user.linkFirebase(firebaseUid);

        return userRepository.save(user);
    }

    /**
     * Stores the Google profile photo so it can be used as the default avatar.
     * Google serves 96px photos by default; ask for a sharper one.
     */
    private UserEntity syncGoogleAvatar(UserEntity user, String picture) {

        if (picture == null || picture.isBlank() || picture.length() > 1000) {
            return user;
        }

        String url = picture.replace("=s96-c", "=s256-c");

        if (url.equals(user.getGoogleAvatarUrl())) {
            return user;
        }

        user.updateGoogleAvatarUrl(url);

        return userRepository.save(user);
    }

    public void logout(String refreshToken) {
        refreshTokenService.revoke(refreshToken);
    }

    @Transactional
    public TokenPairResponse refresh(String rawToken) {

        RefreshTokenService.RotationResult result =
                refreshTokenService.rotate(rawToken);

        return new TokenPairResponse(
                jwtService.generateToken(result.user()),
                result.refreshToken(),
                "Bearer",
                jwtService.getExpirationMs() / 1000,
                userProfileService.toInfo(result.user())
        );
    }

    /**
     * Creates an access JWT and a refresh token.
     */
    private AuthResponse createAuthResponse(UserEntity user) {

        // Generate short-lived access JWT.
        String accessToken = jwtService.generateToken(user);

        // Generate and persist the refresh token hash.
        RefreshTokenService.IssuedRefreshToken issuedRefreshToken =
                refreshTokenService.issue(user);

        return new AuthResponse(
                accessToken,
                issuedRefreshToken.rawToken(),
                "Bearer",
                jwtService.getExpirationMs() / 1000,
                userProfileService.toInfo(user)
        );
    }

    /**
     * Normalize email addresses consistently.
     */
    private String normalizeEmail(String email) {

        if (email == null || email.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Email is required"
            );
        }

        return email.trim().toLowerCase(java.util.Locale.ROOT);
    }
}