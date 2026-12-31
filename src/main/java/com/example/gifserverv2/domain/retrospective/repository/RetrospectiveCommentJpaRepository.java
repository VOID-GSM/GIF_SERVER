package com.example.gifserverv2.domain.retrospective.repository;

import com.example.gifserverv2.domain.retrospective.entity.RetrospectiveCommentJpaEntity;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

public interface RetrospectiveCommentJpaRepository extends JpaRepository<RetrospectiveCommentJpaEntity, Long> {

    @Query("SELECT c FROM RetrospectiveCommentJpaEntity c WHERE c.retrospectiveId = :retrospectiveId " +
            "AND c.hidden = false AND c.deletedAt IS NULL AND (:lastId IS NULL OR c.id < :lastId) ORDER BY c.id DESC")
    List<RetrospectiveCommentJpaEntity> findVisibleBefore(@Param("retrospectiveId") Long retrospectiveId,
                                                          @Param("lastId") Long lastId, Pageable pageable);

    long countByRetrospectiveIdAndHiddenFalseAndDeletedAtIsNull(Long retrospectiveId);

    @Query("SELECT c.retrospectiveId AS targetId, COUNT(c) AS total FROM RetrospectiveCommentJpaEntity c " +
            "WHERE c.retrospectiveId IN :retrospectiveIds AND c.hidden = false AND c.deletedAt IS NULL " +
            "GROUP BY c.retrospectiveId")
    List<TargetCount> countVisibleByRetrospectiveIdIn(@Param("retrospectiveIds") Collection<Long> retrospectiveIds);

    // 지우고 다시 쓰는 방식으로 제한을 피하지 못하게 삭제·숨김 댓글도 센다
    long countByUserIdAndCreatedAtAfter(Long userId, Instant since);

    @Modifying
    @Query("DELETE FROM RetrospectiveCommentJpaEntity c WHERE c.retrospectiveId = :retrospectiveId")
    void deleteAllByRetrospectiveId(@Param("retrospectiveId") Long retrospectiveId);
}
