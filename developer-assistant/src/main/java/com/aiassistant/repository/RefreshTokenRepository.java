package com.aiassistant.repository;

import com.aiassistant.entity.RefreshTokenEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface RefreshTokenRepository
        extends JpaRepository<RefreshTokenEntity, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        select r from RefreshTokenEntity r
        join fetch r.user
        where r.tokenHash = :hash
    """)
    Optional<RefreshTokenEntity> findByHashForUpdate(
            @Param("hash") String hash
    );

    @Modifying
    @Query("""
        update RefreshTokenEntity r
        set r.revokedAt = CURRENT_TIMESTAMP
        where r.familyId = :familyId
        and r.revokedAt is null
    """)
    void revokeFamily(@Param("familyId") String familyId);

    @Modifying
    @Query("""
        update RefreshTokenEntity r
        set r.revokedAt = CURRENT_TIMESTAMP
        where r.user.id = :userId
        and r.revokedAt is null
    """)
    void revokeAllForUser(@Param("userId") String userId);
}