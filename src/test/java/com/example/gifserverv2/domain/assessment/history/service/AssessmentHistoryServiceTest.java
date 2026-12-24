package com.example.gifserverv2.domain.assessment.history.service;

import com.example.gifserverv2.domain.assessment.catchase.entity.CatChaseRound;
import com.example.gifserverv2.domain.assessment.catchase.repository.CatChaseRoundRepository;
import com.example.gifserverv2.domain.assessment.common.AssessmentType;
import com.example.gifserverv2.domain.assessment.history.dto.response.GetMyAssessmentsResponse;
import com.example.gifserverv2.domain.assessment.history.dto.response.GetMyAssessmentsResponse.Record;
import com.example.gifserverv2.domain.assessment.roadmaking.entity.RoadMakingRound;
import com.example.gifserverv2.domain.assessment.ranking.service.AssessmentRankingCalculator;
import com.example.gifserverv2.domain.assessment.roadmaking.repository.RoadMakingRoundRepository;
import com.example.gifserverv2.domain.assessment.roadmaking.service.BoardMapper;
import com.example.gifserverv2.domain.assessment.roadmaking.service.ProblemGenerator;
import com.example.gifserverv2.domain.assessment.roadmaking.service.RoadMakingService;
import com.example.gifserverv2.domain.coin.entity.CoinAccount;
import com.example.gifserverv2.domain.coin.repository.CoinAccountRepository;
import com.example.gifserverv2.domain.coin.service.CoinAccountOpener;
import com.example.gifserverv2.domain.coin.service.CoinService;
import com.example.gifserverv2.domain.user.entity.Role;
import com.example.gifserverv2.domain.user.entity.UserEntity;
import com.example.gifserverv2.domain.user.repository.UserRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

import java.time.Duration;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect"
})
@Import({AssessmentHistoryService.class, RoadMakingService.class, ProblemGenerator.class, BoardMapper.class,
        CoinService.class, CoinAccountOpener.class, AssessmentRankingCalculator.class, AssessmentHistoryServiceTest.Config.class})
class AssessmentHistoryServiceTest {

    @TestConfiguration
    static class Config {
        @Bean
        ObjectMapper objectMapper() {
            return new ObjectMapper();
        }
    }

    private static final Long USER_ID = 1L;
    private static final Long OTHER_USER_ID = 2L;

    @Autowired AssessmentHistoryService service;
    @Autowired CatChaseRoundRepository catChaseRoundRepository;
    @Autowired RoadMakingRoundRepository roadMakingRoundRepository;
    @Autowired UserRepository userRepository;
    @Autowired CoinAccountRepository coinAccountRepository;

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
    void 제한_시간이_지난_진행_중_라운드는_종료하고_코인을_지급한_뒤_집계한다() {
        Long userId = userRepository.save(new UserEntity("a@gsm.hs.kr", "홍길동", "1101", Role.USER, "1")).getId();
        RoadMakingRound expired = RoadMakingRound.start(userId, 5, LocalDateTime.now().minusMinutes(10), Duration.ofMinutes(5));
        expired.markSolved();
        expired.markSolved();
        expired.markWrong();
        roadMakingRoundRepository.save(expired);

        GetMyAssessmentsResponse response = service.getMyAssessments(userId, 1, 20);

        assertThat(response.roadMaking().roundCount()).isEqualTo(1);
        assertThat(response.roadMaking().bestCorrectCount()).isEqualTo(2);
        assertThat(response.roadMaking().totalEarnedCoin()).isEqualTo(20 + 2 * 10);
        assertThat(response.recentRecords().content()).singleElement().satisfies(record -> {
            assertThat(record.finished()).isTrue();
            assertThat(record.completed()).isTrue();
            assertThat(record.earnedCoin()).isEqualTo(40);
        });
        assertThat(coinAccountRepository.findByUserId(userId).map(CoinAccount::getBalance)).contains(40);
    }

    @Test
    void 응답이_없는_만료_라운드는_이탈로_종료하고_코인은_없다() {
        Long userId = userRepository.save(new UserEntity("b@gsm.hs.kr", "김철수", "1102", Role.USER, "1")).getId();
        roadMakingRoundRepository.save(RoadMakingRound.start(userId, 5, LocalDateTime.now().minusMinutes(10), Duration.ofMinutes(5)));

        GetMyAssessmentsResponse response = service.getMyAssessments(userId, 1, 20);

        assertThat(response.recentRecords().content()).singleElement().satisfies(record -> {
            assertThat(record.finished()).isTrue();
            assertThat(record.completed()).isFalse();
            assertThat(record.earnedCoin()).isZero();
        });
        assertThat(response.roadMaking().bestCorrectCount()).isNull();
    }

    @Test
    void 페이지_크기가_1보다_작으면_1로_50보다_크면_50으로_보정한다() {
        for (int i = 0; i < 3; i++) {
            catChaseRoundRepository.save(completedCatChase(USER_ID, 10, 5));
        }

        assertThat(service.getMyAssessments(USER_ID, 1, 0).recentRecords().content()).hasSize(1);
        assertThat(service.getMyAssessments(USER_ID, 1, -5).recentRecords().hasNext()).isTrue();
        assertThat(service.getMyAssessments(USER_ID, 1, 1000).recentRecords().content()).hasSize(3);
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
