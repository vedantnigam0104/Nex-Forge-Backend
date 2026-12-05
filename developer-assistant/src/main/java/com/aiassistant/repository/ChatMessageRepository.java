package com.aiassistant.repository;

import com.aiassistant.entity.ChatMessageEntity;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface ChatMessageRepository
        extends JpaRepository<ChatMessageEntity, Long> {
    boolean existsByConversation_Id(String chatId);

    // Newest first; the caller reverses the list
    @Query("""
            select m from ChatMessageEntity m
            where m.conversation.id = :chatId
            order by m.id desc
            """)
    List<ChatMessageEntity> findRecent(
            @Param("chatId") String chatId,
            Pageable pageable);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from ChatMessageEntity m where m.conversation.id = :chatId")
    void deleteAllByChatId(@Param("chatId") String chatId);
}