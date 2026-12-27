package com.example.gifserverv2.domain.auth.repository;

import com.example.gifserverv2.domain.auth.entity.RefreshTokenJpaEntity;
import com.example.gifserverv2.domain.auth.entity.RefreshTokenRevokeReason;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Optional;

public interface RefreshTokenJpaRepository extends JpaRepository<RefreshTokenJpaEntity, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from RefreshTokenJpaEntity t where t.tokenHash = :tokenHash")
    Optional<RefreshTokenJpaEntity> findByTokenHashForUpdate(@Param("tokenHash") String tokenHash);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from RefreshTokenJpaEntity t where t.id = :id")
    Optional<RefreshTokenJpaEntity> findByIdForUpdate(@Param("id") Long id);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update RefreshTokenJpaEntity t set t.revokedAt = :now, t.revokeReason = :reason "
            + "where t.userId = :userId and t.revokedAt is null")
    int revokeAllActiveByUserId(@Param("userId") Long userId,
                                @Param("now") LocalDateTime now,
                                @Param("reason") RefreshTokenRevokeReason reason);

    // 로그인 트랜잭션 안에서 불리므로 영속성 컨텍스트를 비우지 않는다(로그인 중인 사용자 엔티티가 분리되지 않게)
    @Modifying(flushAutomatically = true)
    @Query("delete from RefreshTokenJpaEntity t where t.userId = :userId and t.expiresAt < :now")
    int deleteByUserIdAndExpiresAtBefore(@Param("userId") Long userId, @Param("now") LocalDateTime now);
}
