package com.example.gifserverv2.domain.assessment.catchase.repository;

import com.example.gifserverv2.domain.assessment.catchase.entity.CatChaseRound;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface CatChaseRoundRepository extends JpaRepository<CatChaseRound, Long> {
    List<CatChaseRound> findAllByUserIdOrderByCreatedAtDesc(Long userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<CatChaseRound> findByIdAndUserId(Long id, Long userId);

    List<CatChaseRound> findAllByCompletedTrueAndQuestionCount(int questionCount);

    /** [from, to) 사이에 마쳐 코인을 받은 라운드 수. 모두 틀려 0코인인 라운드는 세지 않는다 */
    @Query("SELECT COUNT(r) FROM CatChaseRound r WHERE r.userId = :userId AND r.coinRewarded = true "
            + "AND r.correctCount > 0 AND r.finishedAt >= :from AND r.finishedAt < :to")
    long countRewardedRounds(@Param("userId") Long userId, @Param("from") LocalDateTime from,
                             @Param("to") LocalDateTime to);

    // 문항 수 도입 이전 라운드(questionCount = 0)는 finishedAt 이 없어도 진행 중이 아니므로 뺀다
    Optional<CatChaseRound> findFirstByUserIdAndFinishedAtIsNullAndQuestionCountGreaterThanOrderByCreatedAtDesc(
            Long userId, int questionCount);
}
