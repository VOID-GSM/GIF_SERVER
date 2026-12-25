package com.example.gifserverv2.domain.project.repository;

import com.example.gifserverv2.domain.project.entity.Project;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface ProjectRepository extends JpaRepository<Project, Long> {

    boolean existsByTeamName(String teamName);

    @Query("""
    SELECT DISTINCT p FROM Project p
    JOIN p.members pm
    JOIN UserEntity u ON u.id = pm.userId
    WHERE CAST(SUBSTRING(u.studentNumber, 1, 1) AS integer) = :grade
    """)
    List<Project> findByGrade(@Param("grade") Integer grade);

    /**
     * 프로젝트명·팀명 부분 일치 검색 (#413). pattern 은 소문자로 바꾸고 '!' 로 이스케이프한 LIKE 패턴이다.
     * grade 가 null 이면 전체 학년, 아니면 findByGrade 와 같이 팀원 학번 첫 자리로 거른다.
     * 학년순(학년 없는 프로젝트는 맨 뒤), 같은 학년은 id 순.
     */
    @Query("""
    SELECT p FROM Project p
    WHERE (LOWER(p.name) LIKE :pattern ESCAPE '!' OR LOWER(p.teamName) LIKE :pattern ESCAPE '!')
      AND (:grade IS NULL OR EXISTS (
        SELECT 1 FROM ProjectMember pm JOIN UserEntity u ON u.id = pm.userId
        WHERE pm.project = p AND CAST(SUBSTRING(u.studentNumber, 1, 1) AS integer) = :grade
      ))
    ORDER BY p.grade ASC NULLS LAST, p.id ASC
    """)
    List<Project> search(@Param("pattern") String pattern, @Param("grade") Integer grade);
}
