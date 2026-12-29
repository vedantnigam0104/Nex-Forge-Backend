package com.aiassistant.repository;

import com.aiassistant.entity.DocumentEntity;
import com.aiassistant.enums.DocumentStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface DocumentRepository
        extends JpaRepository<DocumentEntity, String> {

    Optional<DocumentEntity> findByIdAndOwner_Id(
            String id,
            String userId
    );

    Optional<DocumentEntity> findTopByOwner_IdOrderByUploadedAtDesc(
            String userId
    );

    List<DocumentEntity> findAllByOwner_Id(
            String userId
    );

    List<DocumentEntity> findAllByIdInAndOwner_Id(
            Collection<String> ids,
            String userId
    );

    // Used on startup to find audio that was interrupted by a restart
    List<DocumentEntity> findAllByStatus(DocumentStatus status);

    // Limits how many recordings one user can have waiting at the same time
    long countByOwner_IdAndStatus(String userId, DocumentStatus status);

    // Disk space a user's stored recordings and videos take up, in bytes
    @Query("select coalesce(sum(d.mediaSizeBytes), 0) from DocumentEntity d where d.owner.id = :userId")
    long sumMediaBytesByOwner(@Param("userId") String userId);
}