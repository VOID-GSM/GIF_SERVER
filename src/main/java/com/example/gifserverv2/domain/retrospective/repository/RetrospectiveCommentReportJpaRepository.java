package com.example.gifserverv2.domain.retrospective.repository;

import com.example.gifserverv2.domain.retrospective.entity.RetrospectiveCommentReportJpaEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface RetrospectiveCommentReportJpaRepository extends JpaRepository<RetrospectiveCommentReportJpaEntity, Long> {

    boolean existsByCommentIdAndReporterId(Long commentId, Long reporterId);

    @Query(value = "SELECT r.commentId FROM RetrospectiveCommentReportJpaEntity r " +
            "JOIN RetrospectiveCommentJpaEntity c ON c.id = r.commentId WHERE c.deletedAt IS NULL " +
            "GROUP BY r.commentId ORDER BY MAX(r.id) DESC",
            countQuery = "SELECT COUNT(DISTINCT r.commentId) FROM RetrospectiveCommentReportJpaEntity r " +
                    "JOIN RetrospectiveCommentJpaEntity c ON c.id = r.commentId WHERE c.deletedAt IS NULL")
    Page<Long> findReportedCommentIds(Pageable pageable);

    List<RetrospectiveCommentReportJpaEntity> findAllByCommentIdInOrderByIdDesc(Collection<Long> commentIds);

    @Modifying
    @Query("DELETE FROM RetrospectiveCommentReportJpaEntity r WHERE r.commentId IN " +
            "(SELECT c.id FROM RetrospectiveCommentJpaEntity c WHERE c.retrospectiveId = :retrospectiveId)")
    void deleteAllByRetrospectiveId(@Param("retrospectiveId") Long retrospectiveId);
}
