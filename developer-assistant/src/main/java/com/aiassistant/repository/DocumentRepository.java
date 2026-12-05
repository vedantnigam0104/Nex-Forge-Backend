package com.aiassistant.repository;

import com.aiassistant.entity.DocumentEntity;
import org.springframework.data.jpa.repository.JpaRepository;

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
}