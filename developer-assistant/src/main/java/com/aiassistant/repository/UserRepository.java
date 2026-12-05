package com.aiassistant.repository;

import com.aiassistant.entity.UserEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface UserRepository
        extends JpaRepository<UserEntity, String> {

    Optional<UserEntity> findByEmail(String email);

    Optional<UserEntity> findByFirebaseUid(String firebaseUid);

    boolean existsByEmail(String email);

    Optional<UserEntity> findByIdAndEnabledTrue(String id);
}