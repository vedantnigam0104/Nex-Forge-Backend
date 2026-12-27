package com.aiassistant.repository;

import com.aiassistant.entity.DocumentChunkEntity;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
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

        // Audio only (null for PDFs)
        Double getStartSeconds();

        Double getEndSeconds();

        String getContent();
    }

    @Query("""
    select c.id as id, c.embedding as embedding
    from DocumentChunkEntity c
    where c.document.owner.id = :userId
""")
    List<ChunkVectorView> findVectorsByOwner(
            @Param("userId") String userId
    );

    @Query("""
    select c.id as id, c.embedding as embedding
    from DocumentChunkEntity c
    where c.document.owner.id = :userId
    and c.document.id in :documentIds
""")
    List<ChunkVectorView> findVectorsByOwnerAndDocumentIds(
            @Param("userId") String userId,
            @Param("documentIds") Collection<String> documentIds
    );

    @Query("""
    select c from DocumentChunkEntity c
    join fetch c.document d
    where c.id in :ids
    and d.owner.id = :userId
""")
    List<DocumentChunkEntity> findWithDocumentByIdInAndOwner(
            @Param("ids") Collection<Long> ids,
            @Param("userId") String userId
    );

    @Query("select c.id as id, c.embedding as embedding from DocumentChunkEntity c")
    List<ChunkVectorView> findAllVectors();

    @Query("""
    select c.chunkIndex as chunkIndex,
           c.pageNumber as pageNumber,
           c.startSeconds as startSeconds,
           c.endSeconds as endSeconds,
           c.content as content
    from DocumentChunkEntity c
    where c.document.id = :documentId
    and c.document.owner.id = :userId
    order by c.chunkIndex asc
""")
    List<ChunkTextView> findOwnedDocumentChunks(
            @Param("documentId") String documentId,
            @Param("userId") String userId
    );

    List<ChunkTextView>
    findByDocument_IdAndDocument_Owner_IdOrderByChunkIndexAsc(
            String documentId,
            String userId
    );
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

    long countByDocument_Id(String documentId);

    // Deleting a document: remove its chunks explicitly instead of relying on the
    // database foreign key being ON DELETE CASCADE (an old table may lack it).
    @Modifying
    @Query("delete from DocumentChunkEntity c where c.document.id = :documentId")
    void deleteAllByDocumentId(@Param("documentId") String documentId);
}