package com.example.gifserverv2.domain.award.repository;

import com.example.gifserverv2.domain.award.entity.AwardTieDecisionJpaEntity;
import com.example.gifserverv2.domain.award.entity.AwardType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface AwardTieDecisionJpaRepository extends JpaRepository<AwardTieDecisionJpaEntity, Long> {

    Optional<AwardTieDecisionJpaEntity> findByTypeAndGrade(AwardType type, int grade);

    List<AwardTieDecisionJpaEntity> findByType(AwardType type);

    @Modifying(flushAutomatically = true)
    @Query("DELETE FROM AwardTieDecisionJpaEntity d WHERE d.type = :type")
    void deleteByType(@Param("type") AwardType type);

    @Modifying(flushAutomatically = true)
    @Query("DELETE FROM AwardTieDecisionJpaEntity d WHERE d.type = :type AND d.grade = :grade")
    int deleteByTypeAndGrade(@Param("type") AwardType type, @Param("grade") int grade);
}
