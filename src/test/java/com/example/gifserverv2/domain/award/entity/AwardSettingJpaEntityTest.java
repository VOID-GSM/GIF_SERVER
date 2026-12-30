package com.example.gifserverv2.domain.award.entity;

import com.example.gifserverv2.domain.user.entity.AccountType;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

class AwardSettingJpaEntityTest {

    private static final LocalDateTime START = LocalDateTime.of(2026, 12, 28, 9, 0);
    private static final LocalDateTime END = LocalDateTime.of(2026, 12, 28, 18, 0);

    @Test
    void 투표_기간은_양_끝을_포함한다() {
        AwardSettingJpaEntity setting = AwardSettingJpaEntity.defaults();
        setting.update(null, null, null, null, START, END, null, null, null, 1L, START);

        assertThat(setting.isVotingOpen(START)).isTrue();
        assertThat(setting.isVotingOpen(END)).isTrue();
        assertThat(setting.isVotingOpen(START.minusNanos(1))).isFalse();
        assertThat(setting.isVotingOpen(END.plusNanos(1))).isFalse();
    }

    @Test
    void 수상팀은_종료_뒤_30초가_지나야_확정할_수_있다() {
        AwardSettingJpaEntity setting = AwardSettingJpaEntity.defaults();
        setting.update(null, null, null, null, START, END, null, null, null, 1L, START);

        assertThat(setting.isVotingEnded(END.plusNanos(1))).isTrue();
        assertThat(setting.isWinnerFinalizable(END.plusNanos(1))).isFalse();
        assertThat(setting.isWinnerFinalizable(END.plusSeconds(30))).isFalse();
        assertThat(setting.isWinnerFinalizable(END.plusSeconds(30).plusNanos(1))).isTrue();
    }

    @Test
    void 기본값은_모두_꺼져_있고_기간은_올해_기본_기간이다() {
        AwardSettingJpaEntity setting = AwardSettingJpaEntity.defaults();

        assertThat(setting.getEffectiveStartAt(START)).isEqualTo(LocalDateTime.of(2026, 12, 28, 10, 0, 0));
        assertThat(setting.getEffectiveEndAt(START)).isEqualTo(LocalDateTime.of(2026, 12, 29, 23, 59, 59));
        for (AccountType type : AccountType.values()) {
            assertThat(setting.isVoterEnabled(type)).isFalse();
        }
        for (AwardType type : AwardType.values()) {
            assertThat(setting.isPublished(type)).isFalse();
        }
        assertThat(setting.isTypeEnabled(AwardType.POPULAR)).isTrue();
        assertThat(setting.isTypeEnabled(AwardType.WORST)).isFalse();
        assertThat(setting.getUpdatedAt()).isNull();
    }

    @Test
    void 기간을_넣지_않으면_올해_12월_28일_10시부터_29일_끝까지_열린다() {
        AwardSettingJpaEntity setting = AwardSettingJpaEntity.defaults();

        assertThat(setting.isVotingOpen(LocalDateTime.of(2026, 12, 28, 10, 0, 0))).isTrue();
        assertThat(setting.isVotingOpen(LocalDateTime.of(2026, 12, 28, 9, 59, 59))).isFalse();
        assertThat(setting.isVotingOpen(LocalDateTime.of(2026, 12, 29, 23, 59, 59))).isTrue();
        assertThat(setting.isVotingOpen(LocalDateTime.of(2026, 12, 27, 23, 59, 59))).isFalse();
        assertThat(setting.isVotingOpen(LocalDateTime.of(2026, 12, 30, 0, 0, 0))).isFalse();
    }

    @Test
    void 한쪽만_넣으면_나머지는_기본값을_쓴다() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 24, 12, 0);
        AwardSettingJpaEntity onlyStart = AwardSettingJpaEntity.defaults();
        onlyStart.update(null, null, null, null, LocalDateTime.of(2026, 12, 1, 0, 0), null, null, null, null, 1L, now);
        AwardSettingJpaEntity onlyEnd = AwardSettingJpaEntity.defaults();
        onlyEnd.update(null, null, null, null, null, LocalDateTime.of(2026, 12, 31, 0, 0), null, null, null, 1L, now);

        assertThat(onlyStart.isVotingOpen(now)).isTrue();
        assertThat(onlyStart.getEffectiveEndAt(now)).isEqualTo(LocalDateTime.of(2026, 12, 29, 23, 59, 59));
        assertThat(onlyEnd.isVotingOpen(now)).isFalse();
        assertThat(onlyEnd.getEffectiveStartAt(now)).isEqualTo(LocalDateTime.of(2026, 12, 28, 10, 0, 0));
        assertThat(onlyEnd.isVotingOpen(LocalDateTime.of(2026, 12, 30, 12, 0))).isTrue();
    }

    @Test
    void 기간_없이_저장된_설정은_해가_바뀌어도_저장한_해의_기본_기간을_쓴다() {
        AwardSettingJpaEntity setting = AwardSettingJpaEntity.defaults();
        setting.update(true, null, null, null, null, null, null, null, null, 1L, LocalDateTime.of(2026, 12, 22, 10, 0));
        LocalDateTime nextYear = LocalDateTime.of(2027, 1, 4, 12, 0);

        assertThat(setting.getEffectiveStartAt(nextYear)).isEqualTo(LocalDateTime.of(2026, 12, 28, 10, 0, 0));
        assertThat(setting.getEffectiveEndAt(nextYear)).isEqualTo(LocalDateTime.of(2026, 12, 29, 23, 59, 59));
        assertThat(setting.isVotingOpen(nextYear)).isFalse();
        assertThat(setting.isVotingOpen(LocalDateTime.of(2026, 12, 28, 12, 0))).isTrue();
    }

    @Test
    void 저장한_적_없는_설정은_조회하는_해의_기본_기간을_쓴다() {
        AwardSettingJpaEntity setting = AwardSettingJpaEntity.defaults();

        assertThat(setting.getEffectiveStartAt(LocalDateTime.of(2027, 1, 4, 12, 0)))
                .isEqualTo(LocalDateTime.of(2027, 12, 28, 10, 0, 0));
    }

    @Test
    void 부분_수정은_null인_값을_유지한다() {
        AwardSettingJpaEntity setting = AwardSettingJpaEntity.defaults();
        setting.update(true, null, null, true, START, END, null, null, true, 1L, START);
        setting.update(null, true, null, null, null, null, null, null, null, 2L, END);

        assertThat(setting.isStudentEnabled()).isTrue();
        assertThat(setting.isTeacherEnabled()).isTrue();
        assertThat(setting.isExternalEnabled()).isFalse();
        assertThat(setting.isTypeEnabled(AwardType.WORST)).isTrue();
        assertThat(setting.isShowVoteCount()).isTrue();
        assertThat(setting.getStartAt()).isEqualTo(START);
        assertThat(setting.getEndAt()).isEqualTo(END);
        assertThat(setting.getUpdatedBy()).isEqualTo(2L);
        assertThat(setting.getUpdatedAt()).isEqualTo(END);
    }
}
