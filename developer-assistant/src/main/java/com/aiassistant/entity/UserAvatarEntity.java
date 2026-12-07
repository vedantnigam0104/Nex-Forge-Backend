package com.aiassistant.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * A user's uploaded profile picture, stored as a data URL.
 *
 * It lives in its own table on purpose: the JWT filter loads the user row on
 * every request, and the picture should not be dragged along each time.
 */
@Entity
@Table(name = "user_avatars")
public class UserAvatarEntity {

    @Id
    @Column(name = "user_id", length = 36)
    private String userId;

    @Column(name = "data_url", nullable = false, columnDefinition = "TEXT")
    private String dataUrl;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected UserAvatarEntity() {}

    public UserAvatarEntity(String userId, String dataUrl) {
        this.userId = userId;
        this.dataUrl = dataUrl;
        this.updatedAt = Instant.now();
    }

    public void replace(String dataUrl) {
        this.dataUrl = dataUrl;
        this.updatedAt = Instant.now();
    }

    public String getUserId() {
        return userId;
    }

    public String getDataUrl() {
        return dataUrl;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}