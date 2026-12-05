package com.aiassistant.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(
        name = "documents",
        indexes = @Index(
                name = "idx_document_owner",
                columnList = "owner_id"
        )
)
public class DocumentEntity {

    @Id
    @Column(length = 36, nullable = false, updatable = false)
    private String id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "owner_id", nullable = false)
    private UserEntity owner;

    @Column(name = "file_name", nullable = false, length = 255)
    private String fileName;

    @Column(name = "page_count", nullable = false)
    private int pageCount;

    @Column(name = "character_count", nullable = false)
    private int characterCount;

    @Column(name = "uploaded_at", nullable = false, updatable = false)
    private Instant uploadedAt;

    protected DocumentEntity() {}

    public DocumentEntity(
            String id,
            UserEntity owner,
            String fileName,
            int pageCount,
            int characterCount) {

        this.id = id;
        this.owner = owner;
        this.fileName = fileName;
        this.pageCount = pageCount;
        this.characterCount = characterCount;
        this.uploadedAt = Instant.now();
    }

    public String getId() {
        return id;
    }

    public UserEntity getOwner() {
        return owner;
    }

    public String getFileName() {
        return fileName;
    }

    public int getPageCount() {
        return pageCount;
    }

    public int getCharacterCount() {
        return characterCount;
    }

    public Instant getUploadedAt() {
        return uploadedAt;
    }
}