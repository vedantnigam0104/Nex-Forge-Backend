package com.aiassistant.service;

import com.aiassistant.dto.*;
import com.aiassistant.auth.JwtService;
import com.aiassistant.entity.UserEntity;
import com.aiassistant.repository.UserRepository;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseToken;

import dev.langchain4j.exception.AuthenticationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.*;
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

    public AuthService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            AuthenticationManager authenticationManager,
            JwtService jwtService) {

        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.authenticationManager = authenticationManager;
        this.jwtService = jwtService;
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {

        String email = request.email().trim().toLowerCase();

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

        userRepository.save(user);

        return createAuthResponse(user);
    }

    public AuthResponse login(LoginRequest request) {

        String email = request.email().trim().toLowerCase();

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
                .orElseThrow();

        return createAuthResponse(user);
    }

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

            email = email.toLowerCase().trim();

            String finalEmail = email;
            UserEntity user = userRepository
                    .findByFirebaseUid(firebaseUid)
                    .orElseGet(() -> linkOrCreateGoogleUser(
                            firebaseUid,
                            finalEmail,
                            decodedToken.getName(),
                            emailVerified
                    ));

            if (!user.isEnabled()) {
                throw new ResponseStatusException(
                        HttpStatus.FORBIDDEN,
                        "Account is disabled"
                );
            }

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

    private UserEntity linkOrCreateGoogleUser(
            String firebaseUid,
            String email,
            String displayName,
            boolean emailVerified) {

        // Link an existing email/password account only after
        // Firebase has confirmed the email address.
        UserEntity user = userRepository.findByEmail(email)
                .orElseGet(() -> new UserEntity(
                        displayName == null || displayName.isBlank()
                                ? email.substring(0, email.indexOf('@'))
                                : displayName,
                        email,
                        null
                ));

        if (user.getFirebaseUid() != null &&
                !user.getFirebaseUid().equals(firebaseUid)) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "This account is linked to another Google identity"
            );
        }

        user.linkFirebase(firebaseUid);

        return userRepository.save(user);
    }

    private AuthResponse createAuthResponse(UserEntity user) {

        String token = jwtService.generateToken(user);

        return new AuthResponse(
                token,
                "Bearer",
                jwtService.getExpirationMs() / 1000,
                new AuthResponse.UserInfo(
                        user.getId(),
                        user.getName(),
                        user.getEmail(),
                        user.getRole().name()
                )
        );
    }
}