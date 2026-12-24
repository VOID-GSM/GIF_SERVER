package com.example.gifserverv2.domain.project.repository;

import com.example.gifserverv2.domain.user.entity.UserEntity;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface UserSearchRepository extends JpaRepository<UserEntity, Long> {

    // 팀원으로 추가할 수 있는 사용자(재학생)만 찾는다. 외부 사용자·선생님은 추가가 400이라 후보에서 뺀다 (#396)
    @Query("SELECT u FROM UserEntity u "
            + "WHERE u.role = com.example.gifserverv2.domain.user.entity.Role.USER AND u.adminRole IS NULL "
            + "AND (u.name LIKE CONCAT('%', :keyword, '%') OR u.studentNumber LIKE CONCAT('%', :keyword, '%')) "
            + "ORDER BY u.studentNumber ASC, u.id ASC")
    List<UserEntity> searchStudents(@Param("keyword") String keyword, Pageable pageable);

    List<UserEntity> findByNameContainingOrStudentNumberContaining(String name, String studentNumber);
}
