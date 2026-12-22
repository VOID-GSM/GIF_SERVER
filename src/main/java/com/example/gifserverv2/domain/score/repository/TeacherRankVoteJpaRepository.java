package com.example.gifserverv2.domain.score.repository;

import com.example.gifserverv2.domain.score.entity.TeacherRankVoteJpaEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface TeacherRankVoteJpaRepository extends JpaRepository<TeacherRankVoteJpaEntity, Long> {

    List<TeacherRankVoteJpaEntity> findByEvaluatorIdAndGradeOrderByVoteRankAsc(Long evaluatorId, int grade);

    List<TeacherRankVoteJpaEntity> findByGrade(int grade);

    // 엔티티 삭제(파생 deleteBy)는 flush 때 INSERT 가 DELETE 보다 먼저 나가 같은 키로 다시 넣으면 유니크 제약에 걸린다.
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM TeacherRankVoteJpaEntity v WHERE v.evaluatorId = :evaluatorId AND v.grade = :grade")
    int deleteByEvaluatorIdAndGrade(@Param("evaluatorId") Long evaluatorId, @Param("grade") int grade);
}
