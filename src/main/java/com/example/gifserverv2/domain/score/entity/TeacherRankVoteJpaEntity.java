package com.example.gifserverv2.domain.score.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 선생님 한 명이 학년마다 고른 1·2·3등 팀(#350). 칸마다 한 행이고, 저장할 때 학년 단위로 지우고 다시 넣는다.
 * 컬럼명을 rank 로 하지 않는다. MySQL 8 예약어(RANK 윈도 함수)다.
 */
@Entity
@Table(name = "teacher_rank_vote",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_teacher_rank_vote_evaluator_grade_rank",
                        columnNames = {"evaluator_id", "grade", "vote_rank"}),
                @UniqueConstraint(name = "uk_teacher_rank_vote_evaluator_grade_project",
                        columnNames = {"evaluator_id", "grade", "project_id"})
        },
        indexes = @Index(name = "idx_teacher_rank_vote_grade", columnList = "grade"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class TeacherRankVoteJpaEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "evaluator_id", nullable = false)
    private Long evaluatorId;

    @Column(name = "grade", nullable = false)
    private int grade;

    @Column(name = "vote_rank", nullable = false)
    private int voteRank;

    @Column(name = "project_id", nullable = false)
    private Long projectId;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    private TeacherRankVoteJpaEntity(Long evaluatorId, int grade, int voteRank, Long projectId, LocalDateTime now) {
        if (voteRank < 1 || voteRank > 3) {
            throw new IllegalStateException("voteRank must be between 1 and 3: " + voteRank);
        }
        this.evaluatorId = evaluatorId;
        this.grade = grade;
        this.voteRank = voteRank;
        this.projectId = projectId;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public static TeacherRankVoteJpaEntity of(Long evaluatorId, int grade, int voteRank, Long projectId, LocalDateTime now) {
        return new TeacherRankVoteJpaEntity(evaluatorId, grade, voteRank, projectId, now);
    }
}
