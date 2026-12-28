package com.example.gifserverv2.domain.award.repository;

import com.example.gifserverv2.domain.award.entity.AwardSettingJpaEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface AwardSettingJpaRepository extends JpaRepository<AwardSettingJpaEntity, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM AwardSettingJpaEntity s WHERE s.id = :id")
    Optional<AwardSettingJpaEntity> findByIdForUpdate(@Param("id") Long id);

    /** 설정 행이 없으면 저장하지 않은 기본값(모두 꺼짐)을 돌려준다. 조회는 행을 만들지 않는다. */
    default AwardSettingJpaEntity findOrDefault() {
        return findById(AwardSettingJpaEntity.SINGLETON_ID).orElseGet(AwardSettingJpaEntity::defaults);
    }
}
