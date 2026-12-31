package com.example.gifserverv2.domain.retrospective.repository;

import com.example.gifserverv2.domain.retrospective.entity.RetrospectiveReportJpaEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface RetrospectiveReportJpaRepository extends JpaRepository<RetrospectiveReportJpaEntity, Long> {

    boolean existsByRetrospectiveIdAndReporterId(Long retrospectiveId, Long reporterId);

    @Query(value = "SELECT r.retrospectiveId FROM RetrospectiveReportJpaEntity r " +
            "JOIN Retrospective p ON p.id = r.retrospectiveId " +
            "GROUP BY r.retrospectiveId ORDER BY MAX(r.id) DESC",
            countQuery = "SELECT COUNT(DISTINCT r.retrospectiveId) FROM RetrospectiveReportJpaEntity r " +
                    "JOIN Retrospective p ON p.id = r.retrospectiveId")
    Page<Long> findReportedRetrospectiveIds(Pageable pageable);

    List<RetrospectiveReportJpaEntity> findAllByRetrospectiveIdInOrderByIdDesc(Collection<Long> retrospectiveIds);

    @Modifying
    @Query("DELETE FROM RetrospectiveReportJpaEntity r WHERE r.retrospectiveId = :retrospectiveId")
    void deleteAllByRetrospectiveId(@Param("retrospectiveId") Long retrospectiveId);
}
