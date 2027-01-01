package com.example.gifserverv2.domain.retrospective.repository;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Page;
import com.example.gifserverv2.domain.retrospective.entity.RetrospectiveLikeJpaEntity;
import com.example.gifserverv2.domain.retrospective.entity.RetrospectiveVisibility;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface RetrospectiveLikeJpaRepository extends JpaRepository<RetrospectiveLikeJpaEntity, Long> {

    boolean existsByRetrospectiveIdAndUserId(Long retrospectiveId, Long userId);

    long countByRetrospectiveId(Long retrospectiveId);

    Page<RetrospectiveLikeJpaEntity> findAllByRetrospectiveIdOrderByCreatedAtDescIdDesc(Long retrospectiveId, Pageable pageable);

    @Query("SELECT l.retrospectiveId AS targetId, COUNT(l) AS total FROM RetrospectiveLikeJpaEntity l " +
            "WHERE l.retrospectiveId IN :retrospectiveIds GROUP BY l.retrospectiveId")
    List<TargetCount> countByRetrospectiveIdIn(@Param("retrospectiveIds") Collection<Long> retrospectiveIds);

    // 마이페이지: 지금 볼 수 없는 기록(임시 저장, 남의 비공개·숨긴 기록)은 뺀다. 기준은 기록 목록과 같다
    @Query(value = "SELECT new com.example.gifserverv2.domain.retrospective.repository.RetrospectiveLikeWithPost(l, r) " +
            "FROM RetrospectiveLikeJpaEntity l, Retrospective r " +
            "WHERE r.id = l.retrospectiveId AND l.userId = :userId " +
            "AND r.isDraft = false AND (r.visibility = :publicVisibility OR r.userId = :userId) " +
            "AND (r.hidden = false OR r.userId = :userId) " +
            "ORDER BY l.createdAt DESC, l.id DESC",
            countQuery = "SELECT COUNT(l) FROM RetrospectiveLikeJpaEntity l, Retrospective r " +
                    "WHERE r.id = l.retrospectiveId AND l.userId = :userId " +
                    "AND r.isDraft = false AND (r.visibility = :publicVisibility OR r.userId = :userId) " +
                    "AND (r.hidden = false OR r.userId = :userId)")
    Page<RetrospectiveLikeWithPost> findMine(@Param("userId") Long userId,
                                             @Param("publicVisibility") RetrospectiveVisibility publicVisibility,
                                             Pageable pageable);

    @Query("SELECT l.retrospectiveId FROM RetrospectiveLikeJpaEntity l " +
            "WHERE l.userId = :userId AND l.retrospectiveId IN :retrospectiveIds")
    List<Long> findLikedRetrospectiveIds(@Param("userId") Long userId,
                                         @Param("retrospectiveIds") Collection<Long> retrospectiveIds);

    @Modifying
    @Query("DELETE FROM RetrospectiveLikeJpaEntity l WHERE l.retrospectiveId = :retrospectiveId AND l.userId = :userId")
    void deleteByRetrospectiveIdAndUserId(@Param("retrospectiveId") Long retrospectiveId, @Param("userId") Long userId);

    @Modifying
    @Query("DELETE FROM RetrospectiveLikeJpaEntity l WHERE l.retrospectiveId = :retrospectiveId")
    void deleteAllByRetrospectiveId(@Param("retrospectiveId") Long retrospectiveId);
}
