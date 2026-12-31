package com.example.gifserverv2.domain.award.repository;

import com.example.gifserverv2.domain.award.entity.AwardType;
import com.example.gifserverv2.domain.award.entity.AwardWinnerSnapshotJpaEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface AwardWinnerSnapshotJpaRepository extends JpaRepository<AwardWinnerSnapshotJpaEntity, Long> {

    List<AwardWinnerSnapshotJpaEntity> findByTypeOrderByGradeAscProjectIdAsc(AwardType type);

    List<AwardWinnerSnapshotJpaEntity> findByTypeAndGradeOrderByProjectIdAsc(AwardType type, int grade);

    @Modifying(flushAutomatically = true)
    @Query("DELETE FROM AwardWinnerSnapshotJpaEntity s WHERE s.type = :type")
    int deleteByType(@Param("type") AwardType type);
}
