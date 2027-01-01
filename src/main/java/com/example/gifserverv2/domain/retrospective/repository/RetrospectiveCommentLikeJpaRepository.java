package com.example.gifserverv2.domain.retrospective.repository;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Page;
import com.example.gifserverv2.domain.retrospective.entity.RetrospectiveCommentLikeJpaEntity;
import com.example.gifserverv2.domain.retrospective.entity.RetrospectiveVisibility;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface RetrospectiveCommentLikeJpaRepository extends JpaRepository<RetrospectiveCommentLikeJpaEntity, Long> {

    boolean existsByCommentIdAndUserId(Long commentId, Long userId);

    long countByCommentId(Long commentId);

    Page<RetrospectiveCommentLikeJpaEntity> findAllByCommentIdOrderByCreatedAtDescIdDesc(Long commentId, Pageable pageable);

    @Query("SELECT l.commentId AS targetId, COUNT(l) AS total FROM RetrospectiveCommentLikeJpaEntity l " +
            "WHERE l.commentId IN :commentIds GROUP BY l.commentId")
    List<TargetCount> countByCommentIdIn(@Param("commentIds") Collection<Long> commentIds);

    // 마이페이지: 숨기거나 지운 댓글과 댓글을 볼 수 없는 기록(임시 저장, 숨긴 기록, 남의 비공개 기록)의 댓글은 뺀다.
    // 기준은 댓글 목록(RetrospectiveAccessGuard)과 같아, 숨긴 기록은 작성자 본인에게도 뺀다
    @Query(value = "SELECT new com.example.gifserverv2.domain.retrospective.repository.RetrospectiveCommentLikeWithComment(l, c, r) " +
            "FROM RetrospectiveCommentLikeJpaEntity l, RetrospectiveCommentJpaEntity c, Retrospective r " +
            "WHERE c.id = l.commentId AND r.id = c.retrospectiveId AND l.userId = :userId " +
            "AND c.hidden = false AND c.deletedAt IS NULL " +
            "AND r.isDraft = false AND (r.visibility = :publicVisibility OR r.userId = :userId) " +
            "AND r.hidden = false " +
            "ORDER BY l.createdAt DESC, l.id DESC",
            countQuery = "SELECT COUNT(l) FROM RetrospectiveCommentLikeJpaEntity l, RetrospectiveCommentJpaEntity c, Retrospective r " +
                    "WHERE c.id = l.commentId AND r.id = c.retrospectiveId AND l.userId = :userId " +
                    "AND c.hidden = false AND c.deletedAt IS NULL " +
                    "AND r.isDraft = false AND (r.visibility = :publicVisibility OR r.userId = :userId) " +
                    "AND r.hidden = false")
    Page<RetrospectiveCommentLikeWithComment> findMine(@Param("userId") Long userId,
                                                       @Param("publicVisibility") RetrospectiveVisibility publicVisibility,
                                                       Pageable pageable);

    @Query("SELECT l.commentId FROM RetrospectiveCommentLikeJpaEntity l " +
            "WHERE l.userId = :userId AND l.commentId IN :commentIds")
    List<Long> findLikedCommentIds(@Param("userId") Long userId, @Param("commentIds") Collection<Long> commentIds);

    @Modifying
    @Query("DELETE FROM RetrospectiveCommentLikeJpaEntity l WHERE l.commentId = :commentId AND l.userId = :userId")
    void deleteByCommentIdAndUserId(@Param("commentId") Long commentId, @Param("userId") Long userId);

    @Modifying
    @Query("DELETE FROM RetrospectiveCommentLikeJpaEntity l WHERE l.commentId IN " +
            "(SELECT c.id FROM RetrospectiveCommentJpaEntity c WHERE c.retrospectiveId = :retrospectiveId)")
    void deleteAllByRetrospectiveId(@Param("retrospectiveId") Long retrospectiveId);
}
