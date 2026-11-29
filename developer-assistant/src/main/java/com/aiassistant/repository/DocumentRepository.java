package com.aiassistant.repository;

import com.aiassistant.entity.DocumentEntity;

import org.springframework.data.jpa.repository.JpaRepository;

public interface DocumentRepository
        extends JpaRepository<DocumentEntity, String> {
}