package com.aiassistant.repository;

import com.aiassistant.entity.ConversationEntity;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ConversationRepository
        extends JpaRepository<ConversationEntity, String> {
}