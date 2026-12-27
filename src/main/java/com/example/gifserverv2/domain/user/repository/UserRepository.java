package com.example.gifserverv2.domain.user.repository;

import com.example.gifserverv2.domain.user.entity.AdminRole;
import com.example.gifserverv2.domain.user.entity.UserEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface UserRepository extends JpaRepository<UserEntity, Long> {

    Optional<UserEntity> findByEmail(String email);

    /** 인증번호 로그인이 같은 이름의 계정을 고를 때, 동시에 일어나는 역할 변경과 서로 덮어쓰지 않도록 잠근다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT u FROM UserEntity u WHERE u.name = :name ORDER BY u.id")
    List<UserEntity> findAllByNameForUpdate(@Param("name") String name);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT u FROM UserEntity u WHERE u.email = :email")
    Optional<UserEntity> findByEmailForUpdate(@Param("email") String email);

    /** 사용자별 개수 제한(예: 개인 링크 5개)을 동시 요청에서도 지키기 위해 사용자 행을 잠근다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT u FROM UserEntity u WHERE u.id = :id")
    Optional<UserEntity> findByIdForUpdate(@Param("id") Long id);

    boolean existsByAdminTeamAndIdNotAndAdminRoleIsNotNull(String adminTeam, Long id);

    /** 재학생·선생님 계정 ID. 외부 사용자는 학교 화면(성적 공지 등)을 열 수 없어 뺀다 (#400) */
    @Query("SELECT u.id FROM UserEntity u WHERE u.role IN ("
            + "com.example.gifserverv2.domain.user.entity.Role.USER, com.example.gifserverv2.domain.user.entity.Role.ADMIN)")
    List<Long> findAllSchoolUserIds();

    @Query("SELECT u.id FROM UserEntity u WHERE u.grade = :grade AND u.adminRole IS NULL "
            + "AND u.role = com.example.gifserverv2.domain.user.entity.Role.USER")
    List<Long> findStudentIdsByGrade(@Param("grade") String grade);

    /** 학생 계정(선생님·외부 사용자 제외) ID */
    @Query("SELECT u.id FROM UserEntity u WHERE u.adminRole IS NULL "
            + "AND u.role = com.example.gifserverv2.domain.user.entity.Role.USER")
    List<Long> findAllStudentIds();

    List<UserEntity> findAllByAdminRoleIsNotNull();

    /** 선생님(ADMIN) 역할이나 관리자 역할이 남아 있는 계정 */
    @Query("SELECT u FROM UserEntity u WHERE u.adminRole IS NOT NULL "
            + "OR u.role = com.example.gifserverv2.domain.user.entity.Role.ADMIN")
    List<UserEntity> findAllWithAdminAccess();

    List<UserEntity> findAllByAdminRoleIsNotNullAndAdminRoleNotOrderByNameAscIdAsc(AdminRole excludedAdminRole);

    /** 학생 계정(선생님·외부 사용자 제외)을 학번 순으로 가져온다. */
    @Query("SELECT u FROM UserEntity u WHERE u.adminRole IS NULL "
            + "AND u.role = com.example.gifserverv2.domain.user.entity.Role.USER ORDER BY u.studentNumber")
    List<UserEntity> findAllStudents();

    @Query("SELECT u.id FROM UserEntity u WHERE u.adminRole = :adminRole")
    List<Long> findUserIdsByAdminRole(@Param("adminRole") AdminRole adminRole);

    Optional<UserEntity> findByGithubUsername(String githubUsername);

    /** 다른 사용자가 이 GitHub 계정을 연동했다가 해제하며 남긴 집계 시작 시각을 지운다. */
    @Modifying(flushAutomatically = true)
    @Query("UPDATE UserEntity u SET u.githubDisconnectedUsername = NULL, u.githubConnectedAt = NULL "
            + "WHERE u.id <> :userId AND LOWER(u.githubDisconnectedUsername) = LOWER(:githubUsername)")
    void clearDisconnectedGithubOfOthers(@Param("userId") Long userId, @Param("githubUsername") String githubUsername);
} 