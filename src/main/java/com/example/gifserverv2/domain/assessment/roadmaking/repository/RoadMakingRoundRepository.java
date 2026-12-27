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

    /** [from, to) 사이에 마쳐 코인을 받은 라운드 수. 모두 틀려 0코인인 라운드는 세지 않는다 */
    @Query("SELECT COUNT(r) FROM RoadMakingRound r WHERE r.userId = :userId AND r.coinRewarded = true "
            + "AND r.solvedCount > 0 AND r.finishedAt >= :from AND r.finishedAt < :to")
    long countRewardedRounds(@Param("userId") Long userId, @Param("from") LocalDateTime from,
                             @Param("to") LocalDateTime to);

    // 잠그지 않고 id 만 읽는다. 엔티티를 영속성 컨텍스트에 올리지 않아, 이어서 PK 로 잠가 읽을 때 최신 값을 받는다
    @Query("SELECT r.id FROM RoadMakingRound r WHERE r.userId = :userId AND r.status = :status AND r.expiresAt < :now")
    List<Long> findExpiredRoundIds(@Param("userId") Long userId, @Param("status") RoundStatus status,
                                   @Param("now") LocalDateTime now);
}