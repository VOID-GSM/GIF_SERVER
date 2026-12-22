package com.example.gifserverv2.domain.award.entity;

import com.example.gifserverv2.domain.user.entity.AccountType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;

/**
 * 한 사용자가 상·학년마다 고른 한 팀(#352). grade 는 고른 팀의 학년이다(투표자 학년 아님).
 * 컬럼명을 type 으로 하지 않는다(MySQL 키워드).
 */
@Entity
@Table(name = "award_vote",
        uniqueConstraints = @UniqueConstraint(name = "uk_award_vote_user_type_grade",
                columnNames = {"user_id", "award_type", "grade"}),
        indexes = @Index(name = "idx_award_vote_type_grade", columnList = "award_type, grade"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AwardVoteJpaEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "account_type", nullable = false, length = 20)
    private AccountType accountType;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "award_type", nullable = false, length = 20)
    private AwardType type;

    @Column(name = "grade", nullable = false)
    private int grade;

    @Column(name = "project_id", nullable = false)
    private Long projectId;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    private AwardVoteJpaEntity(Long userId, AccountType accountType, AwardType type, int grade, Long projectId,
                               LocalDateTime now) {
        this.userId = userId;
        this.accountType = accountType;
        this.type = type;
        this.grade = grade;
        this.projectId = projectId;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public static AwardVoteJpaEntity of(Long userId, AccountType accountType, AwardType type, int grade, Long projectId,
                                        LocalDateTime now) {
        return new AwardVoteJpaEntity(userId, accountType, type, grade, projectId, now);
    }

    public void changeProject(Long projectId, AccountType accountType, LocalDateTime now) {
        this.projectId = projectId;
        this.accountType = accountType;
        this.updatedAt = now;
    }
}
