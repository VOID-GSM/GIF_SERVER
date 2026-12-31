package com.example.gifserverv2.domain.retrospective.repository;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Page;
import com.example.gifserverv2.domain.retrospective.entity.RetrospectiveCommentLikeJpaEntity;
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
