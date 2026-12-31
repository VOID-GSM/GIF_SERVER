package com.example.gifserverv2.domain.retrospective.repository;

import com.example.gifserverv2.domain.retrospective.entity.Retrospective;
import com.example.gifserverv2.domain.retrospective.entity.RetrospectiveCategory;
import com.example.gifserverv2.domain.retrospective.entity.RetrospectiveVisibility;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface RetrospectiveRepository extends JpaRepository<Retrospective, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM Retrospective r WHERE r.id = :id")
    Optional<Retrospective> findByIdForUpdate(@Param("id") Long id);

    List<Retrospective> findAllByIsDraftTrueAndUserIdOrderByUpdatedAtDesc(Long userId);

    Page<Retrospective> findAllByUserIdAndIsDraftFalseAndHiddenFalseAndVisibility(Long userId, RetrospectiveVisibility visibility, Pageable pageable);

    Page<Retrospective> findAllByUserIdAndIsDraftFalse(Long userId, Pageable pageable);

    @Query("""
            SELECT r FROM Retrospective r
            WHERE r.isDraft = false
              AND (r.visibility = :publicVisibility OR r.userId = :userId)
              AND (r.hidden = false OR r.userId = :userId)
              AND (:category IS NULL OR r.category = :category)
              AND (:keyword IS NULL OR r.title LIKE CONCAT('%', :keyword, '%') OR r.content LIKE CONCAT('%', :keyword, '%'))
              AND (:bookmarkedOnly = false OR EXISTS (
                    SELECT 1 FROM RetrospectiveBookmark b
                    WHERE b.retrospectiveId = r.id AND b.userId = :userId))
              AND (:mineOnly = false OR r.userId = :userId)
            """)
    Page<Retrospective> search(
            @Param("userId") Long userId,
            @Param("publicVisibility") RetrospectiveVisibility publicVisibility,
            @Param("category") RetrospectiveCategory category,
            @Param("keyword") String keyword,
            @Param("bookmarkedOnly") boolean bookmarkedOnly,
            @Param("mineOnly") boolean mineOnly,
            Pageable pageable
    );
}