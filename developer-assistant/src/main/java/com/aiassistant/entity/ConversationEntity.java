package com.aiassistant.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(
        name = "conversations",
        indexes = @Index(
                name = "idx_conversation_owner",
                columnList = "owner_id"
        )
)
public class ConversationEntity {

    @Id
    @Column(length = 100, nullable = false, updatable = false)
    private String id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "owner_id", nullable = false)
    private UserEntity owner;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected ConversationEntity() {}

    public ConversationEntity(String id, UserEntity owner) {
        this.id = id;
        this.owner = owner;

        Instant now = Instant.now();
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void touch() {
        this.updatedAt = Instant.now();
    }

    public String getId() {
        return id;
    }

    public UserEntity getOwner() {
        return owner;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}