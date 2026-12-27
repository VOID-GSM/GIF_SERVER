package com.example.gifserverv2.domain.award.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;

/**
 * 동점인 상·학년에서 MASTER 가 정한 수상팀(#464). 조회할 때 동점 팀에 들어 있을 때만 적용한다.
 * 취소하면 공동 수상으로 돌아가도록 확정된 수상팀(award_winner_snapshot)은 고치지 않고 따로 저장한다.
 */
@Entity
@Table(name = "award_tie_decision",
        uniqueConstraints = @UniqueConstraint(name = "uk_award_tie_decision_type_grade",
                columnNames = {"award_type", "grade"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AwardTieDecisionJpaEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "award_type", nullable = false, length = 20)
    private AwardType type;

    @Column(name = "grade", nullable = false)
    private int grade;

    @Column(name = "project_id", nullable = false)
    private Long projectId;

    @Column(name = "decided_by", nullable = false)
    private Long decidedBy;

    @Column(name = "decided_at", nullable = false)
    private LocalDateTime decidedAt;

    private AwardTieDecisionJpaEntity(AwardType type, int grade, Long projectId, Long decidedBy, LocalDateTime now) {
        this.type = type;
        this.grade = grade;
        this.projectId = projectId;
        this.decidedBy = decidedBy;
        this.decidedAt = now;
    }

    public static AwardTieDecisionJpaEntity of(AwardType type, int grade, Long projectId, Long decidedBy, LocalDateTime now) {
        return new AwardTieDecisionJpaEntity(type, grade, projectId, decidedBy, now);
    }

    public void changeProject(Long projectId, Long decidedBy, LocalDateTime now) {
        this.projectId = projectId;
        this.decidedBy = decidedBy;
        this.decidedAt = now;
    }
}
