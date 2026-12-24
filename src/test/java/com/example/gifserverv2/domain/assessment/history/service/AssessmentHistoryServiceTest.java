package com.example.gifserverv2.domain.assessment.history.service;

import com.example.gifserverv2.domain.assessment.catchase.entity.CatChaseRound;
import com.example.gifserverv2.domain.assessment.catchase.repository.CatChaseRoundRepository;
import com.example.gifserverv2.domain.assessment.common.AssessmentType;
import com.example.gifserverv2.domain.assessment.history.dto.response.GetMyAssessmentsResponse;
import com.example.gifserverv2.domain.assessment.history.dto.response.GetMyAssessmentsResponse.Record;
import com.example.gifserverv2.domain.assessment.roadmaking.entity.RoadMakingRound;
import com.example.gifserverv2.domain.assessment.roadmaking.repository.RoadMakingRoundRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;

import java.time.Duration;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect"
})
@Import(AssessmentHistoryService.class)
class AssessmentHistoryServiceTest {

    private static final Long USER_ID = 1L;
    private static final Long OTHER_USER_ID = 2L;

    @Autowired AssessmentHistoryService service;
    @Autowired CatChaseRoundRepository catChaseRoundRepository;
    @Autowired RoadMakingRoundRepository roadMakingRoundRepository;

    @Test
    void 기록이_없으면_횟수_0과_빈_목록을_준다() {
        GetMyAssessmentsResponse response = service.getMyAssessments(USER_ID, 1, 20);

        assertThat(response.catChase().roundCount()).isZero();
        assertThat(response.catChase().bestCorrectCount()).isNull();
        assertThat(response.catChase().lastPlayedAt()).isNull();
        assertThat(response.roadMaking().totalEarnedCoin()).isZero();
        assertThat(response.recentRecords().content()).isEmpty();
        assertThat(response.recentRecords().totalElements()).isZero();
        assertThat(response.recentRecords().hasNext()).isFalse();
    }

    @Test
    void 검사별_응시_횟수_최고_점수_누적_코인을_완료한_라운드_기준으로_집계한다() {
        catChaseRoundRepository.save(completedCatChase(USER_ID, 10, 7));
        catChaseRoundRepository.save(completedCatChase(USER_ID, 10, 9));
        catChaseRoundRepository.save(abandonedCatChase(USER_ID, 10, 10));
        catChaseRoundRepository.save(completedCatChase(OTHER_USER_ID, 10, 10));

        GetMyAssessmentsResponse response = service.getMyAssessments(USER_ID, 1, 20);

        assertThat(response.catChase().roundCount()).isEqualTo(3);
        assertThat(response.catChase().bestCorrectCount()).isEqualTo(9);
        assertThat(response.catChase().bestQuestionCount()).isEqualTo(10);
        assertThat(response.catChase().totalEarnedCoin()).isEqualTo((20 + 70) + (20 + 90));
        assertThat(response.catChase().lastPlayedAt()).isNotNull();
        assertThat(response.roadMaking().roundCount()).isZero();
    }

    @Test
    void 최근_기록은_두_검사를_합쳐_시작_시각_최신순으로_페이지를_나눈다() {
        LocalDateTime base = LocalDateTime.now().minusDays(1);
        RoadMakingRound older = roadMakingRoundRepository.save(completedRoadMaking(USER_ID, base, 5, 3));
        RoadMakingRound newer = roadMakingRoundRepository.save(completedRoadMaking(USER_ID, base.plusHours(1), 5, 4));
        CatChaseRound latest = catChaseRoundRepository.save(completedCatChase(USER_ID, 10, 6));

        GetMyAssessmentsResponse first = service.getMyAssessments(USER_ID, 1, 2);
        GetMyAssessmentsResponse second = service.getMyAssessments(USER_ID, 2, 2);

        assertThat(first.recentRecords().content())
                .extracting(Record::type, Record::roundId)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(AssessmentType.CAT_CHASE, latest.getId()),
                        org.assertj.core.groups.Tuple.tuple(AssessmentType.ROAD_MAKING, newer.getId()));
        assertThat(first.recentRecords().totalElements()).isEqualTo(3);
        assertThat(first.recentRecords().hasNext()).isTrue();
        assertThat(second.recentRecords().content()).extracting(Record::roundId).containsExactly(older.getId());
        assertThat(second.recentRecords().hasNext()).isFalse();
        assertThat(first.roadMaking().bestCorrectCount()).isEqualTo(4);
        assertThat(first.roadMaking().lastPlayedAt()).isEqualTo(newer.getStartedAt());
    }

    @Test
    void 진행_중인_라운드는_횟수에는_들어가고_최고_점수에서는_빠진다() {
        roadMakingRoundRepository.save(RoadMakingRound.start(USER_ID, 5, LocalDateTime.now(), Duration.ofMinutes(10)));

        GetMyAssessmentsResponse response = service.getMyAssessments(USER_ID, 1, 20);

        assertThat(response.roadMaking().roundCount()).isEqualTo(1);
        assertThat(response.roadMaking().bestCorrectCount()).isNull();
        assertThat(response.recentRecords().content().get(0).finished()).isFalse();
        assertThat(response.recentRecords().content().get(0).finishedAt()).isNull();
    }

    @Test
    void 페이지_번호와_크기가_범위를_벗어나면_보정한다() {
        catChaseRoundRepository.save(completedCatChase(USER_ID, 10, 5));

        assertThat(service.getMyAssessments(USER_ID, 0, 0).recentRecords().content()).hasSize(1);
        assertThat(service.getMyAssessments(USER_ID, 5, 20).recentRecords().content()).isEmpty();
        assertThat(service.getMyAssessments(USER_ID, 1, 1000).recentRecords().content()).hasSize(1);
    }

    private static CatChaseRound completedCatChase(Long userId, int questionCount, int correctCount) {
        CatChaseRound round = CatChaseRound.start(userId, questionCount);
        for (int i = 0; i < questionCount; i++) {
            round.recordAnswer(i < correctCount);
        }
        round.complete(LocalDateTime.now());
        round.markCoinRewarded();
        return round;
    }

    private static CatChaseRound abandonedCatChase(Long userId, int questionCount, int correctCount) {
        CatChaseRound round = CatChaseRound.start(userId, questionCount);
        for (int i = 0; i < correctCount; i++) {
            round.recordAnswer(true);
        }
        round.abandon(LocalDateTime.now());
        return round;
    }

    private static RoadMakingRound completedRoadMaking(Long userId, LocalDateTime startedAt, int questionCount,
                                                       int solvedCount) {
        RoadMakingRound round = RoadMakingRound.start(userId, questionCount, startedAt, Duration.ofMinutes(10));
        for (int i = 0; i < questionCount; i++) {
            if (i < solvedCount) {
                round.markSolved();
            } else {
                round.markWrong();
            }
        }
        round.complete(startedAt.plusMinutes(3));
        round.markCoinRewarded();
        return round;
    }
}
