package com.example.gifserverv2.domain.project.repository;

import com.example.gifserverv2.domain.project.entity.ProjectTeacherAssignment;
import com.example.gifserverv2.domain.project.entity.ProjectTeacherAssignment.AssignmentStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ProjectTeacherAssignmentRepository extends JpaRepository<ProjectTeacherAssignment, Long> {

    boolean existsByProjectIdAndTeacherIdAndStatus(Long projectId, Long teacherId, AssignmentStatus status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM ProjectTeacherAssignment a WHERE a.id = :id")
    Optional<ProjectTeacherAssignment> findByIdForUpdate(@Param("id") Long id);

    Optional<ProjectTeacherAssignment> findTopByTeacherIdOrderByIdDesc(Long teacherId);

    Optional<ProjectTeacherAssignment> findTopByProjectIdAndTeacherIdOrderByIdDesc(Long projectId, Long teacherId);

    List<ProjectTeacherAssignment> findAllByTeacherIdOrderByIdDesc(Long teacherId);
}