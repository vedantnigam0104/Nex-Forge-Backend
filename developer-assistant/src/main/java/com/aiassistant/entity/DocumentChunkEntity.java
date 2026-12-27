package com.aiassistant.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;
import org.hibernate.type.SqlTypes;

/**
 * A chunk of a document together with its embedding vector.
 * The vector is stored as a PostgreSQL real[] array.
 */
@Entity
@Table(
        name = "document_chunks",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_document_chunk_index",
                columnNames = {"document_id", "chunk_index"}
        ),
        indexes = @Index(
                name = "idx_document_chunks_document",
                columnList = "document_id"
        )
)
public class DocumentChunkEntity {

    @Id
    @GeneratedValue(
            strategy = GenerationType.SEQUENCE,
            generator = "document_chunks_seq"
    )
    @SequenceGenerator(
            name = "document_chunks_seq",
            sequenceName = "document_chunks_seq",
            allocationSize = 50
    )
    private Long id;

    @Column(name = "page_number")
    private Integer pageNumber;

    /* Audio only: where this chunk sits in the recording, in seconds. */
    @Column(name = "start_seconds")
    private Double startSeconds;

    @Column(name = "end_seconds")
    private Double endSeconds;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "document_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private DocumentEntity document;

    @Column(name = "chunk_index", nullable = false)
    private int chunkIndex;

    @Column(name = "content", nullable = false, columnDefinition = "TEXT")
    private String content;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "embedding", nullable = false, columnDefinition = "real[]")
    private float[] embedding;

    protected DocumentChunkEntity() {
        // required by JPA
    }

    public DocumentChunkEntity(
            DocumentEntity document,
            int chunkIndex,
            Integer pageNumber,
            String content,
            float[] embedding) {

        this.document = document;
        this.chunkIndex = chunkIndex;
        this.pageNumber = pageNumber;

        this.content = content.replace("\0", "");
        this.embedding = embedding.clone();
    }

    /** A chunk of an audio transcript. */
    public DocumentChunkEntity(
            DocumentEntity document,
            int chunkIndex,
            Integer pageNumber,
            String content,
            float[] embedding,
            Double startSeconds,
            Double endSeconds) {

        this(document, chunkIndex, pageNumber, content, embedding);

        this.startSeconds = startSeconds;
        this.endSeconds = endSeconds;
    }

    public Long getId() {
        return id;
    }

    public DocumentEntity getDocument() {
        return document;
    }

    public int getChunkIndex() {
        return chunkIndex;
    }

    public Integer getPageNumber() {
        return pageNumber;
    }

    public Double getStartSeconds() {
        return startSeconds;
    }

    public Double getEndSeconds() {
        return endSeconds;
    }

    public String getContent() {
        return content;
    }

    public float[] getEmbedding() {
        return embedding;
    }
}