package com.aiassistant.repository;

import com.aiassistant.entity.DocumentEntity;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface DocumentRepository
        extends JpaRepository<DocumentEntity, String> {

    Optional<DocumentEntity> findTopByOrderByUploadedAtDesc();
}