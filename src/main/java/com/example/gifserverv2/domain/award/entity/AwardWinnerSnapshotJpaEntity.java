package com.example.gifserverv2.domain.award.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;

/**
 * 확정된 수상팀(#449). 확정 뒤 순위 투표·팀 구성이 바뀌어도 공개된 수상팀은 그대로 보여 준다.
 * 투표가 끝난 뒤 공개하면 그때, 투표가 끝나기 전에 공개했으면 투표가 끝난 뒤 만든다. 공개를 끄거나 투표를 다시 열면 지운다. 프로젝트가 지워져도 보이도록 이름·팀 이름·로고도 저장한다.
 */
@Entity
@Table(name = "award_winner_snapshot",
        indexes = @Index(name = "idx_award_winner_snapshot_type", columnList = "award_type"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AwardWinnerSnapshotJpaEntity {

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

    @Column(name = "name", nullable = false, length = 20)
    private String name;

    @Column(name = "team_name", nullable = false, length = 20)
    private String teamName;

    @Column(name = "logo")
    private String logo;

    @Column(name = "vote_count", nullable = false)
    private int voteCount;

    @Column(name = "vote_rate", nullable = false)
    private double voteRate;

    @Column(name = "tied", nullable = false)
    private boolean tied;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    private AwardWinnerSnapshotJpaEntity(AwardType type, int grade, Long projectId, String name, String teamName,
                                         String logo, int voteCount, double voteRate, boolean tied, LocalDateTime now) {
        this.type = type;
        this.grade = grade;
        this.projectId = projectId;
        this.name = name;
        this.teamName = teamName;
        this.logo = logo;
        this.voteCount = voteCount;
        this.voteRate = voteRate;
        this.tied = tied;
        this.createdAt = now;
    }

    public static AwardWinnerSnapshotJpaEntity of(AwardType type, int grade, Long projectId, String name, String teamName,
                                                  String logo, int voteCount, double voteRate, boolean tied,
                                                  LocalDateTime now) {
        return new AwardWinnerSnapshotJpaEntity(type, grade, projectId, name, teamName, logo, voteCount, voteRate, tied, now);
    }
}
