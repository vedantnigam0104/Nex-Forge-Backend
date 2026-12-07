package com.aiassistant.repository;

import com.aiassistant.entity.UserAvatarEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserAvatarRepository
        extends JpaRepository<UserAvatarEntity, String> {
}