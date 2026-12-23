package com.example.gifserverv2.domain.user.repository;

import com.example.gifserverv2.domain.user.entity.ExternalProfileJpaEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;

public interface ExternalProfileJpaRepository extends JpaRepository<ExternalProfileJpaEntity, Long> {

    boolean existsByUserId(Long userId);

    boolean existsByPhoneHash(String phoneHash);

    Optional<ExternalProfileJpaEntity> findByUserId(Long userId);

    boolean existsByPurgedAtIsNull();

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE ExternalProfileJpaEntity e SET e.name = null, e.phoneEncrypted = null, e.phoneHash = null, "
            + "e.purgedAt = :now WHERE e.purgedAt IS NULL")
    int purgeAll(@Param("now") Instant now);
}
