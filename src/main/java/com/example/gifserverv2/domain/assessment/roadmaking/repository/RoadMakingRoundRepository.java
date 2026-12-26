package com.example.gifserverv2.domain.assessment.roadmaking.repository;

import com.example.gifserverv2.domain.assessment.roadmaking.entity.RoadMakingRound;
import com.example.gifserverv2.domain.assessment.roadmaking.entity.RoundStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface RoadMakingRoundRepository extends JpaRepository<RoadMakingRound, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<RoadMakingRound> findByIdAndUserId(Long id, Long userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<RoadMakingRound> findFirstByUserIdAndStatus(Long userId, RoundStatus status);

    List<RoadMakingRound> findAllByCompletedTrueAndQuestionCount(int questionCount);

    List<RoadMakingRound> findAllByUserIdOrderByStartedAtDescIdDesc(Long userId);

    // 잠그지 않고 id 만 읽는다. 엔티티를 영속성 컨텍스트에 올리지 않아, 이어서 PK 로 잠가 읽을 때 최신 값을 받는다
    @Query("SELECT r.id FROM RoadMakingRound r WHERE r.userId = :userId AND r.status = :status AND r.expiresAt < :now")
    List<Long> findExpiredRoundIds(@Param("userId") Long userId, @Param("status") RoundStatus status,
                                   @Param("now") LocalDateTime now);
}