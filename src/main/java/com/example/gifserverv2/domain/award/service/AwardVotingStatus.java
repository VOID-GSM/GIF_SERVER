package com.example.gifserverv2.domain.award.service;

import com.example.gifserverv2.domain.award.entity.AwardSettingJpaEntity;
import com.example.gifserverv2.domain.award.entity.AwardType;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;

/**
 * 투표 기간과 인기상 결과 공지를 함께 본 상별 투표 상태. 인기상은 결과가 공지되면 기간이 남아 있어도 투표를 닫는다 (#517).
 * popularAnnouncedAt 은 인기상 결과가 사용자에게 보이기 시작한 시각이고, 아직 보이지 않으면 null 이다.
 */
public record AwardVotingStatus(AwardSettingJpaEntity setting, LocalDateTime popularAnnouncedAt) {

    /** 기간과 별개로 그 상의 투표를 받는지. 꺼진 상이거나 결과가 공지됐으면 false */
    public boolean acceptsVotes(AwardType type) {
        return setting.isTypeEnabled(type) && announcedAt(type) == null;
    }

    /** 지금 투표할 수 있는 상이 하나라도 있는지 */
    public boolean isOpen(LocalDateTime now) {
        return setting.isVotingOpen(now) && acceptsAnyVotes();
    }

    public boolean isEnded(AwardType type, LocalDateTime now) {
        return announcedAt(type) != null || setting.isVotingEnded(now);
    }

    /** 닫히기 직전에 검사를 통과한 투표가 커밋될 시간을 두고, 유예가 지나야 수상팀을 확정한다 */
    public boolean isWinnerFinalizable(AwardType type, LocalDateTime now) {
        LocalDateTime announcedAt = announcedAt(type);
        return setting.isWinnerFinalizable(now)
                || (announcedAt != null && now.isAfter(announcedAt.plus(AwardSettingJpaEntity.WINNER_FINALIZE_GRACE)));
    }

    /** 실제로 투표가 끝나는 시각. 공지로 모든 상의 투표가 기간 중에 닫혔으면 닫힌 시각이다 */
    public LocalDateTime closesAt(LocalDateTime now) {
        LocalDateTime endAt = setting.getEffectiveEndAt(now);
        boolean closedDuringPeriod = popularAnnouncedAt != null && !acceptsAnyVotes()
                && popularAnnouncedAt.isAfter(setting.getEffectiveStartAt(now)) && popularAnnouncedAt.isBefore(endAt);
        return closedDuringPeriod ? popularAnnouncedAt.truncatedTo(ChronoUnit.SECONDS) : endAt;
    }

    private boolean acceptsAnyVotes() {
        return Arrays.stream(AwardType.values()).anyMatch(this::acceptsVotes);
    }

    private LocalDateTime announcedAt(AwardType type) {
        return type == AwardType.POPULAR ? popularAnnouncedAt : null;
    }
}
