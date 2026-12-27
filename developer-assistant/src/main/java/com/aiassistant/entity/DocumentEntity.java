package com.aiassistant.entity;

import com.aiassistant.enums.DocumentSourceType;
import com.aiassistant.enums.DocumentStatus;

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

    /*
     * The columns below were added for audio. They are nullable on purpose:
     * documents saved before audio support have no value, which means a
     * PDF that is READY (see the getters).
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "source_type", length = 20)
    private DocumentSourceType sourceType;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", length = 20)
    private DocumentStatus status;

    @Column(name = "duration_seconds")
    private Double durationSeconds;

    @Column(name = "error_message", length = 500)
    private String errorMessage;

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

    /** A recording that has been uploaded but not transcribed yet. */
    public static DocumentEntity pendingAudio(
            String id,
            UserEntity owner,
            String fileName) {

        DocumentEntity document = new DocumentEntity(id, owner, fileName, 0, 0);

        document.sourceType = DocumentSourceType.AUDIO;
        document.status = DocumentStatus.PROCESSING;

        return document;
    }

    public void markReady(double durationSeconds, int characterCount) {
        this.durationSeconds = durationSeconds;
        this.characterCount = characterCount;
        this.status = DocumentStatus.READY;
        this.errorMessage = null;
    }

    public void markFailed(String errorMessage) {
        this.status = DocumentStatus.FAILED;
        this.errorMessage = errorMessage;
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

    public DocumentSourceType getSourceType() {
        return sourceType == null ? DocumentSourceType.PDF : sourceType;
    }

    public DocumentStatus getStatus() {
        return status == null ? DocumentStatus.READY : status;
    }

    public Double getDurationSeconds() {
        return durationSeconds;
    }

    public String getErrorMessage() {
        return errorMessage;
    }
}