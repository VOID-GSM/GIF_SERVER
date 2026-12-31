package com.example.gifserverv2.domain.retrospective.repository;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Page;
import com.example.gifserverv2.domain.retrospective.entity.RetrospectiveLikeJpaEntity;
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
