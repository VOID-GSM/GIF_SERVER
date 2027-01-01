package com.example.gifserverv2.domain.retrospective.repository;

import com.example.gifserverv2.domain.retrospective.entity.RetrospectiveCommentJpaEntity;
import com.example.gifserverv2.domain.retrospective.entity.RetrospectiveVisibility;
import org.springframework.data.domain.Page;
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

    // 마이페이지: 숨긴 댓글은 포함하고, 댓글을 볼 수 없는 기록(임시 저장, 숨긴 기록, 남의 비공개 기록)의 댓글은 뺀다.
    // 기준은 댓글 목록(RetrospectiveAccessGuard)과 같아, 숨긴 기록은 작성자 본인에게도 뺀다
    @Query(value = "SELECT new com.example.gifserverv2.domain.retrospective.repository.RetrospectiveCommentWithPost(c, r) " +
            "FROM RetrospectiveCommentJpaEntity c, Retrospective r " +
            "WHERE r.id = c.retrospectiveId AND c.userId = :userId AND c.deletedAt IS NULL " +
            "AND r.isDraft = false AND (r.visibility = :publicVisibility OR r.userId = :userId) " +
            "AND r.hidden = false " +
            "ORDER BY c.createdAt DESC, c.id DESC",
            countQuery = "SELECT COUNT(c) FROM RetrospectiveCommentJpaEntity c, Retrospective r " +
                    "WHERE r.id = c.retrospectiveId AND c.userId = :userId AND c.deletedAt IS NULL " +
                    "AND r.isDraft = false AND (r.visibility = :publicVisibility OR r.userId = :userId) " +
                    "AND r.hidden = false")
    Page<RetrospectiveCommentWithPost> findMine(@Param("userId") Long userId,
                                                @Param("publicVisibility") RetrospectiveVisibility publicVisibility,
                                                Pageable pageable);

    // 지우고 다시 쓰는 방식으로 제한을 피하지 못하게 삭제·숨김 댓글도 센다
    long countByUserIdAndCreatedAtAfter(Long userId, Instant since);

    @Modifying
    @Query("DELETE FROM RetrospectiveCommentJpaEntity c WHERE c.retrospectiveId = :retrospectiveId")
    void deleteAllByRetrospectiveId(@Param("retrospectiveId") Long retrospectiveId);
}
