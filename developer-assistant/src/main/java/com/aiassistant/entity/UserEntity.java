package com.aiassistant.entity;

import com.aiassistant.enums.UserRole;
import jakarta.persistence.*;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "app_users")
public class UserEntity {

    @Id
    @Column(length = 36)
    private String id;

    @Column(nullable = false, unique = true)
    private String email;

    @Column(name = "password_hash")
    private String passwordHash;

    @Column(name = "firebase_uid", unique = true)
    private String firebaseUid;

    @Column(nullable = false)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private UserRole role;

    @Column(nullable = false)
    private boolean enabled = true;

    /** Profile picture from the user's Google account (refreshed on every Google login). */
    @Column(name = "google_avatar_url", length = 1000)
    private String googleAvatarUrl;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @OneToMany(mappedBy = "owner")
    private List<ConversationEntity> conversations = new ArrayList<>();

    @OneToMany(mappedBy = "owner")
    private List<DocumentEntity> documents = new ArrayList<>();

    protected UserEntity() {}

    public UserEntity(
            String name,
            String email,
            String passwordHash) {

        this.id = UUID.randomUUID().toString();
        this.name = name;
        this.email = email.toLowerCase().trim();
        this.passwordHash = passwordHash;
        this.role = UserRole.USER;
        this.enabled = true;
        this.createdAt = Instant.now();
    }

    public void linkFirebase(String firebaseUid) {
        this.firebaseUid = firebaseUid;
    }

    public void rename(String name) {
        this.name = name;
    }

    public void updatePasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
    }

    public void updateGoogleAvatarUrl(String googleAvatarUrl) {
        this.googleAvatarUrl = googleAvatarUrl;
    }

    public String getGoogleAvatarUrl() {
        return googleAvatarUrl;
    }

    public String getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public String getFirebaseUid() {
        return firebaseUid;
    }

    public String getName() {
        return name;
    }

    public UserRole getRole() {
        return role;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}