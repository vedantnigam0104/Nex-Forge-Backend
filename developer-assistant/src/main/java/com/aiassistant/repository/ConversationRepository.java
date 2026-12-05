package com.aiassistant.repository;

import com.aiassistant.entity.ConversationEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ConversationRepository
        extends JpaRepository<ConversationEntity, String> {

    Optional<ConversationEntity> findByIdAndOwner_Id(
            String id,
            String userId
    );

    List<ConversationEntity> findAllByOwner_IdOrderByUpdatedAtDesc(
            String userId
    );

    boolean existsByIdAndOwner_Id(
            String id,
            String userId
    );
}