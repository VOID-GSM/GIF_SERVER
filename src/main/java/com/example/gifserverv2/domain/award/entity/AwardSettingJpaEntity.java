package com.example.gifserverv2.domain.award.entity;

import com.example.gifserverv2.domain.user.entity.AccountType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Duration;
import java.time.LocalDateTime;

/**
 * 인기상·워스트상 투표 설정(#352). 행은 하나(id = 1)뿐이고 첫 PATCH 때 만든다.
 * 행이 없으면 defaults() 로 모두 꺼진 상태를 쓴다(아무도 투표 못 하고 아무것도 공개 안 됨).
 * 투표 기간이 저장되지 않았으면 기본 기간(12월 28일 10:00 ~ 12월 29일 23:59:59)을 쓴다. 설정을 저장하면 그때 값으로 고정된다 (#382).
 * 기본 기간의 연도는 행이 없으면 지금 연도, 기간 없이 저장된 행(#382 배포 전)이면 마지막으로 저장한 연도다 (#395).
 */
@Entity
@Table(name = "award_setting")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AwardSettingJpaEntity {

    public static final Long SINGLETON_ID = 1L;
    public static final Duration WINNER_FINALIZE_GRACE = Duration.ofSeconds(30);

    @Id
    @Column(name = "id")
    private Long id;

    @Column(name = "student_enabled", nullable = false)
    private boolean studentEnabled;

    @Column(name = "teacher_enabled", nullable = false)
    private boolean teacherEnabled;

    @Column(name = "external_enabled", nullable = false)
    private boolean externalEnabled;

    @Column(name = "worst_enabled", nullable = false)
    private boolean worstEnabled;

    @Column(name = "start_at")
    private LocalDateTime startAt;

    @Column(name = "end_at")
    private LocalDateTime endAt;

    @Column(name = "popular_published", nullable = false)
    private boolean popularPublished;

    // 비공개에서 공개로 바꾼 시각. 비공개이거나 이 컬럼이 생기기 전에 공개했으면 null
    @Column(name = "popular_published_at")
    private LocalDateTime popularPublishedAt;

    @Column(name = "worst_published", nullable = false)
    private boolean worstPublished;

    @Column(name = "show_vote_count", nullable = false)
    private boolean showVoteCount;

    // 수상팀을 확정한 시각. 확정한 수상팀이 0팀이어도 확정했음을 남긴다 (#472)
    @Column(name = "popular_finalized_at")
    private LocalDateTime popularFinalizedAt;

    @Column(name = "worst_finalized_at")
    private LocalDateTime worstFinalizedAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @Column(name = "updated_by")
    private Long updatedBy;

    public static AwardSettingJpaEntity defaults() {
        AwardSettingJpaEntity setting = new AwardSettingJpaEntity();
        setting.id = SINGLETON_ID;
        return setting;
    }

    public boolean isVoterEnabled(AccountType accountType) {
        return switch (accountType) {
            case STUDENT -> studentEnabled;
            case TEACHER -> teacherEnabled;
            case EXTERNAL -> externalEnabled;
        };
    }

    public boolean isTypeEnabled(AwardType type) {
        return type != AwardType.WORST || worstEnabled;
    }

    public boolean isPublished(AwardType type) {
        return switch (type) {
            case POPULAR -> popularPublished;
            case WORST -> worstPublished;
        };
    }

    public boolean isVotingOpen(LocalDateTime now) {
        return !now.isBefore(getEffectiveStartAt(now)) && !now.isAfter(getEffectiveEndAt(now));
    }

    public boolean isVotingEnded(LocalDateTime now) {
        return now.isAfter(getEffectiveEndAt(now));
    }

    /** 종료 직전에 기간 검사를 통과한 투표가 커밋될 시간을 두고, 종료 뒤 유예가 지나야 수상팀을 확정한다 */
    public boolean isWinnerFinalizable(LocalDateTime now) {
        return now.isAfter(getEffectiveEndAt(now).plus(WINNER_FINALIZE_GRACE));
    }

    /** 수상팀을 확정했는지의 유일한 기준. 저장한 수상팀이 있는지로 판단하지 않는다 (#485) */
    public boolean isWinnerFinalized(AwardType type) {
        return switch (type) {
            case POPULAR -> popularFinalizedAt != null;
            case WORST -> worstFinalizedAt != null;
        };
    }

    public void markWinnerFinalized(AwardType type, LocalDateTime now) {
        switch (type) {
            case POPULAR -> popularFinalizedAt = now;
            case WORST -> worstFinalizedAt = now;
        }
    }

    public void clearWinnerFinalized(AwardType type) {
        switch (type) {
            case POPULAR -> popularFinalizedAt = null;
            case WORST -> worstFinalizedAt = null;
        }
    }

    /** 공개했지만 아직 확정하지 않은 상이 있으면 true. 확정할 수 있는 때인지는 보지 않는다 */
    public boolean hasUnfinalizedPublishedWinner() {
        for (AwardType type : AwardType.values()) {
            if (isPublished(type) && !isWinnerFinalized(type)) {
                return true;
            }
        }
        return false;
    }

    /** 실제로 적용되는 투표 시작 시각. 저장되지 않았으면 기본값 */
    public LocalDateTime getEffectiveStartAt(LocalDateTime now) {
        return startAt != null ? startAt : defaultStartAt(defaultYear(now));
    }

    /** 실제로 적용되는 투표 종료 시각(포함). 저장되지 않았으면 기본값 */
    public LocalDateTime getEffectiveEndAt(LocalDateTime now) {
        return endAt != null ? endAt : defaultEndAt(defaultYear(now));
    }

    // 해가 바뀌어도 이미 저장된 설정의 기본 기간이 다음 해로 넘어가지 않게, 저장한 연도를 쓴다
    private int defaultYear(LocalDateTime now) {
        return updatedAt != null ? updatedAt.getYear() : now.getYear();
    }

    public static LocalDateTime defaultStartAt(int year) {
        return LocalDateTime.of(year, 12, 28, 10, 0, 0);
    }

    public static LocalDateTime defaultEndAt(int year) {
        return LocalDateTime.of(year, 12, 29, 23, 59, 59);
    }

    /** null 인자는 기존 값을 유지한다(부분 수정). */
    public void update(Boolean studentEnabled, Boolean teacherEnabled, Boolean externalEnabled, Boolean worstEnabled,
                       LocalDateTime startAt, LocalDateTime endAt,
                       Boolean popularPublished, Boolean worstPublished, Boolean showVoteCount,
                       Long updatedBy, LocalDateTime now) {
        this.studentEnabled = valueOr(studentEnabled, this.studentEnabled);
        this.teacherEnabled = valueOr(teacherEnabled, this.teacherEnabled);
        this.externalEnabled = valueOr(externalEnabled, this.externalEnabled);
        this.worstEnabled = valueOr(worstEnabled, this.worstEnabled);
        this.startAt = startAt != null ? startAt : this.startAt;
        this.endAt = endAt != null ? endAt : this.endAt;
        boolean popularWasPublished = this.popularPublished;
        this.popularPublished = valueOr(popularPublished, this.popularPublished);
        if (this.popularPublished != popularWasPublished) {
            this.popularPublishedAt = this.popularPublished ? now : null;
        }
        this.worstPublished = valueOr(worstPublished, this.worstPublished);
        this.showVoteCount = valueOr(showVoteCount, this.showVoteCount);
        this.updatedBy = updatedBy;
        this.updatedAt = now;
    }

    private static boolean valueOr(Boolean value, boolean current) {
        return value != null ? value : current;
    }
}
