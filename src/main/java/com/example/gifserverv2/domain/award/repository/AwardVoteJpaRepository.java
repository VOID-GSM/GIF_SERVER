package com.example.gifserverv2.domain.award.repository;

import com.example.gifserverv2.domain.award.entity.AwardType;
import com.example.gifserverv2.domain.award.entity.AwardVoteJpaEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface AwardVoteJpaRepository extends JpaRepository<AwardVoteJpaEntity, Long> {

    Optional<AwardVoteJpaEntity> findByUserIdAndTypeAndGrade(Long userId, AwardType type, int grade);

    List<AwardVoteJpaEntity> findByUserId(Long userId);

    List<AwardVoteJpaEntity> findByTypeAndGrade(AwardType type, int grade);
}
