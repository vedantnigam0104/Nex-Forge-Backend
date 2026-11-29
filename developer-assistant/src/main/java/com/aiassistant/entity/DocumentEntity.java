package com.aiassistant.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * An uploaded PDF. Its text is stored as chunks in
 * {@link DocumentChunkEntity}.
 */
@Entity
@Table(name = "documents")
public class DocumentEntity {

    @Id
    @Column(name = "id", length = 36, nullable = false, updatable = false)
    private String id;

    @Column(name = "file_name", nullable = false, length = 255)
    private String fileName;

    @Column(name = "page_count", nullable = false)
    private int pageCount;

    @Column(name = "character_count", nullable = false)
    private int characterCount;

    @Column(name = "uploaded_at", nullable = false, updatable = false)
    private Instant uploadedAt;

    protected DocumentEntity() {
        // required by JPA
    }

    public DocumentEntity(
            String id,
            String fileName,
            int pageCount,
            int characterCount) {

        this.id = id;
        this.fileName = fileName;
        this.pageCount = pageCount;
        this.characterCount = characterCount;
        this.uploadedAt = Instant.now();
    }

    public String getId() {
        return id;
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