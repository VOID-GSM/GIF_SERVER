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
    void 기본값은_모두_꺼져_있고_기간이_없다() {
        AwardSettingJpaEntity setting = AwardSettingJpaEntity.defaults();

        assertThat(setting.isVotingOpen(START)).isFalse();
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
