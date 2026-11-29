package com.aiassistant.repository;

import com.aiassistant.entity.DocumentChunkEntity;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface DocumentChunkRepository
        extends JpaRepository<DocumentChunkEntity, Long> {

    // Lightweight view used for similarity search (no chunk text)
    interface ChunkVectorView {
        Long getId();

        float[] getEmbedding();
    }

    // Lightweight view used when listing the chunks of one document
    interface ChunkTextView {
        Integer getChunkIndex();

        Integer getPageNumber();

        String getContent();
    }

    @Query("select c.id as id, c.embedding as embedding from DocumentChunkEntity c")
    List<ChunkVectorView> findAllVectors();

    // Same as findAllVectors, limited to the given documents
    @Query("""
            select c.id as id, c.embedding as embedding
            from DocumentChunkEntity c
            where c.document.id in :documentIds
            """)
    List<ChunkVectorView> findVectorsByDocumentIds(
            @Param("documentIds") Collection<String> documentIds);

    @Query("""
            select c from DocumentChunkEntity c
            join fetch c.document
            where c.id in :ids
            """)
    List<DocumentChunkEntity> findWithDocumentByIdIn(
            @Param("ids") Collection<Long> ids);

    List<ChunkTextView> findByDocument_IdOrderByChunkIndexAsc(String documentId);
}