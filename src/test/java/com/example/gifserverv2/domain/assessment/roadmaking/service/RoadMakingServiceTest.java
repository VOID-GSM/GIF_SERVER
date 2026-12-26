package com.example.gifserverv2.domain.assessment.roadmaking.service;

import com.example.gifserverv2.domain.assessment.common.dto.StartAssessmentRoundRequest;
import com.example.gifserverv2.domain.assessment.common.AssessmentReward;
import com.example.gifserverv2.domain.assessment.ranking.service.AssessmentRankingCalculator;
import com.example.gifserverv2.domain.assessment.roadmaking.entity.RoadMakingRound;
import com.example.gifserverv2.domain.assessment.roadmaking.repository.RoadMakingRoundRepository;
import com.example.gifserverv2.domain.assessment.roadmaking.dto.request.FencePosition;
import com.example.gifserverv2.domain.assessment.roadmaking.dto.request.SubmitRoadMakingAnswerRequest;
import com.example.gifserverv2.domain.assessment.roadmaking.dto.response.RoadMakingProblemResponse;
import com.example.gifserverv2.domain.assessment.roadmaking.dto.response.RoadMakingRoundDetailResponse;
import com.example.gifserverv2.domain.assessment.roadmaking.dto.response.RoadMakingRoundSummaryResponse;
import com.example.gifserverv2.domain.assessment.roadmaking.dto.response.RoadMakingRoundResultResponse;
import com.example.gifserverv2.domain.assessment.roadmaking.dto.response.SubmitRoadMakingAnswerResponse;
import com.example.gifserverv2.domain.assessment.roadmaking.exception.RoadMakingErrorCode;
import com.example.gifserverv2.domain.assessment.roadmaking.exception.RoadMakingException;
import com.example.gifserverv2.domain.assessment.roadmaking.model.Person;
import com.example.gifserverv2.domain.assessment.roadmaking.model.Position;
import com.example.gifserverv2.domain.assessment.roadmaking.model.Vehicle;
import com.example.gifserverv2.domain.coin.entity.CoinAccount;
import com.example.gifserverv2.domain.coin.repository.CoinAccountRepository;
import com.example.gifserverv2.domain.coin.service.CoinAccountOpener;
import com.example.gifserverv2.domain.coin.service.CoinService;
import com.example.gifserverv2.domain.user.entity.Role;
import com.example.gifserverv2.domain.user.entity.UserEntity;
import com.example.gifserverv2.domain.user.repository.UserRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect"
})
@Import({RoadMakingService.class, ProblemGenerator.class, BoardMapper.class, CoinService.class, CoinAccountOpener.class, AssessmentRankingCalculator.class,
        RoadMakingServiceTest.Config.class})
class RoadMakingServiceTest {

    @TestConfiguration
    static class Config {
        @Bean
        ObjectMapper objectMapper() {
            return new ObjectMapper();
        }
    }

    @Autowired RoadMakingService service;
    @Autowired UserRepository userRepository;
    @Autowired CoinAccountRepository coinAccountRepository;
    @Autowired RoadMakingRoundRepository roundRepository;

    Long userId;

    @BeforeEach
    void setUp() {
        userId = userRepository.save(new UserEntity("a@gsm.hs.kr", "홍길동", "1101", Role.USER, "1")).getId();
    }

    @Test
    void 지정한_문항_수를_모두_풀면_라운드가_자동_종료되고_코인이_지급된다() {
        var start = service.startRound(userId, new StartAssessmentRoundRequest(3));
        assertThat(start.questionCount()).isEqualTo(3);

        RoadMakingProblemResponse problem = start.problem();
        SubmitRoadMakingAnswerResponse response = null;
        for (int i = 0; i < 3; i++) {
            assertThat(problem.sequence()).isEqualTo(i + 1);
            response = service.submit(userId, start.roundId(), problem.problemId(), anyFences(problem));
            problem = response.nextProblem();
        }

        assertThat(problem).isNull();
        RoadMakingRoundResultResponse result = response.result();
        assertThat(result).isNotNull();
        assertThat(result.questionCount()).isEqualTo(3);
        assertThat(result.completed()).isTrue();
        assertThat(result.solvedCount() + result.wrongCount()).isEqualTo(3);
        assertThat(result.earnedCoin()).isEqualTo(result.solvedCount() > 0 ? 20 + 10 * result.solvedCount() : 0);
        assertThat(balanceOf(userId)).isEqualTo(result.earnedCoin());
        assertThat(userRepository.findById(userId).orElseThrow().getCoinBalance()).isEqualTo(result.earnedCoin());

        var ranking = service.getRanking(userId, 3, 7);
        assertThat(ranking.me()).isNotNull();
        assertThat(ranking.me().totalCount()).isEqualTo(3);
    }

    @Test
    void 이미_응답한_문항은_다시_제출할_수_없다() {
        var start = service.startRound(userId, new StartAssessmentRoundRequest(3));
        RoadMakingProblemResponse problem = start.problem();
        service.submit(userId, start.roundId(), problem.problemId(), anyFences(problem));

        assertThatThrownBy(() -> service.submit(userId, start.roundId(), problem.problemId(), anyFences(problem)))
                .isInstanceOf(RoadMakingException.class);
    }

    @Test
    void 중간에_종료하면_코인이_지급되지_않고_랭킹에도_없다() {
        var start = service.startRound(userId, new StartAssessmentRoundRequest(5));
        service.submit(userId, start.roundId(), start.problem().problemId(), anyFences(start.problem()));

        RoadMakingRoundResultResponse result = service.finishRound(userId, start.roundId());

        assertThat(result.completed()).isFalse();
        assertThat(result.earnedCoin()).isZero();
        assertThat(balanceOf(userId)).isZero();
        assertThat(service.getRanking(userId, 5, 7).me()).isNull();
    }

    @Test
    void 한_문항도_풀지_않고_제한_시간이_지나면_코인이_지급되지_않는다() {
        LocalDateTime startedLongAgo = LocalDateTime.now().minusMinutes(10);
        RoadMakingRound round = roundRepository.save(
                RoadMakingRound.start(userId, 3, startedLongAgo, Duration.ofMinutes(5)));

        RoadMakingRoundResultResponse result = service.finishRound(userId, round.getId());

        assertThat(result.completed()).isFalse();
        assertThat(result.earnedCoin()).isZero();
        assertThat(balanceOf(userId)).isZero();
    }

    @Test
    void 같은_문항_수로_다시_시작하면_진행_중인_라운드를_이어간다() {
        var first = service.startRound(userId, new StartAssessmentRoundRequest(3));
        service.submit(userId, first.roundId(), first.problem().problemId(), anyFences(first.problem()));

        var again = service.startRound(userId, new StartAssessmentRoundRequest(3));

        assertThat(again.roundId()).isEqualTo(first.roundId());
        assertThat(again.questionCount()).isEqualTo(3);
        assertThat(again.problem().sequence()).isEqualTo(2);
    }

    @Test
    void 다른_문항_수로_시작하면_진행_중인_라운드는_이탈로_끝나고_새_라운드가_시작된다() {
        var first = service.startRound(userId, new StartAssessmentRoundRequest(5));
        service.submit(userId, first.roundId(), first.problem().problemId(), anyFences(first.problem()));

        var second = service.startRound(userId, new StartAssessmentRoundRequest(3));

        assertThat(second.roundId()).isNotEqualTo(first.roundId());
        assertThat(second.questionCount()).isEqualTo(3);
        assertThat(second.problem().sequence()).isEqualTo(1);

        RoadMakingRoundResultResponse abandoned = service.finishRound(userId, first.roundId());
        assertThat(abandoned.questionCount()).isEqualTo(5);
        assertThat(abandoned.completed()).isFalse();
        assertThat(abandoned.earnedCoin()).isZero();
        assertThat(balanceOf(userId)).isZero();
    }

    @Test
    void 라운드_결과에_문항_수가_담긴다() {
        var start = service.startRound(userId, new StartAssessmentRoundRequest(4));

        assertThat(service.finishRound(userId, start.roundId()).questionCount()).isEqualTo(4);
    }

    @Test
    void 내_라운드_목록은_최신순이고_진행_중인_라운드를_구분한다() {
        var abandoned = service.startRound(userId, new StartAssessmentRoundRequest(5));
        service.submit(userId, abandoned.roundId(), abandoned.problem().problemId(), anyFences(abandoned.problem()));
        service.finishRound(userId, abandoned.roundId());
        var inProgress = service.startRound(userId, new StartAssessmentRoundRequest(3));
        Long otherUserId = userRepository.save(new UserEntity("b@gsm.hs.kr", "김철수", "1102", Role.USER, "1")).getId();
        service.startRound(otherUserId, new StartAssessmentRoundRequest(3));

        List<RoadMakingRoundSummaryResponse> rounds = service.getMyRounds(userId);

        assertThat(rounds).extracting(RoadMakingRoundSummaryResponse::roundId)
                .containsExactly(inProgress.roundId(), abandoned.roundId());
        RoadMakingRoundSummaryResponse current = rounds.get(0);
        assertThat(current.finished()).isFalse();
        assertThat(current.elapsedSeconds()).isNull();
        RoadMakingRoundSummaryResponse finished = rounds.get(1);
        assertThat(finished.finished()).isTrue();
        assertThat(finished.completed()).isFalse();
        assertThat(finished.questionCount()).isEqualTo(5);
        assertThat(finished.solvedCount() + finished.wrongCount()).isEqualTo(1);
        assertThat(finished.accuracy()).isEqualTo(finished.solvedCount() == 1 ? 100.0 : 0.0);
        assertThat(finished.elapsedSeconds()).isNotNull();
        assertThat(finished.earnedCoin()).isZero();
    }

    @Test
    void 제한_시간이_지난_라운드는_목록_조회_시_종료되고_코인이_지급된다() {
        var start = service.startRound(userId, new StartAssessmentRoundRequest(5));
        var submitted = service.submit(userId, start.roundId(), start.problem().problemId(), anyFences(start.problem()));
        RoadMakingRound round = roundRepository.findById(start.roundId()).orElseThrow();
        ReflectionTestUtils.setField(round, "startedAt", LocalDateTime.now().minusMinutes(10));
        ReflectionTestUtils.setField(round, "expiresAt", LocalDateTime.now().minusMinutes(5));
        roundRepository.saveAndFlush(round);

        RoadMakingRoundSummaryResponse summary = service.getMyRounds(userId).get(0);

        assertThat(summary.finished()).isTrue();
        assertThat(summary.completed()).isTrue();
        assertThat(summary.elapsedSeconds()).isEqualTo(300);
        assertThat(summary.earnedCoin()).isEqualTo(submitted.correct() ? 30 : 0);
        assertThat(balanceOf(userId)).isEqualTo(summary.earnedCoin());
    }

    @Test
    void 하루에_코인을_받은_라운드가_세_개면_네_번째_라운드는_0코인이다() {
        LocalDateTime now = LocalDateTime.now();
        for (int i = 0; i < AssessmentReward.DAILY_REWARDED_ROUND_LIMIT; i++) {
            RoadMakingRound rewarded = RoadMakingRound.start(userId, 3, now.minusMinutes(30), Duration.ofMinutes(5));
            rewarded.markSolved();
            rewarded.complete(now.minusMinutes(20));
            rewarded.markCoinRewarded();
            roundRepository.save(rewarded);
        }
        RoadMakingRound expired = RoadMakingRound.start(userId, 3, now.minusMinutes(10), Duration.ofMinutes(5));
        expired.markSolved();
        roundRepository.saveAndFlush(expired);

        RoadMakingRoundSummaryResponse fourth = service.getMyRounds(userId).stream()
                .filter(summary -> summary.roundId().equals(expired.getId()))
                .findFirst().orElseThrow();

        assertThat(fourth.completed()).isTrue();
        assertThat(fourth.earnedCoin()).isZero();
        assertThat(balanceOf(userId)).isZero();
    }

    @Test
    void 시간이_남은_진행_중_라운드는_목록_조회_시_그대로_둔다() {
        var start = service.startRound(userId, new StartAssessmentRoundRequest(5));

        RoadMakingRoundSummaryResponse summary = service.getMyRounds(userId).get(0);

        assertThat(summary.roundId()).isEqualTo(start.roundId());
        assertThat(summary.finished()).isFalse();
        assertThat(roundRepository.findById(start.roundId()).orElseThrow().isInProgress()).isTrue();
    }

    @Test
    void 라운드_상세에_문항별_문제와_제출한_울타리와_정답_여부가_담긴다() {
        var start = service.startRound(userId, new StartAssessmentRoundRequest(3));
        SubmitRoadMakingAnswerRequest firstAnswer = anyFences(start.problem());
        var first = service.submit(userId, start.roundId(), start.problem().problemId(), firstAnswer);

        RoadMakingRoundDetailResponse detail = service.getRound(userId, start.roundId());

        assertThat(detail.roundId()).isEqualTo(start.roundId());
        assertThat(detail.finished()).isFalse();
        assertThat(detail.problems()).hasSize(2);
        RoadMakingRoundDetailResponse.ProblemResult answered = detail.problems().get(0);
        assertThat(answered.problemId()).isEqualTo(start.problem().problemId());
        assertThat(answered.sequence()).isEqualTo(1);
        assertThat(answered.vehicles()).isEqualTo(start.problem().vehicles());
        assertThat(answered.people()).isEqualTo(start.problem().people());
        assertThat(answered.minFenceCount()).isEqualTo(start.problem().minFenceCount());
        assertThat(answered.answered()).isTrue();
        assertThat(answered.correct()).isEqualTo(first.correct());
        assertThat(answered.submittedFences()).containsExactlyElementsOf(firstAnswer.fences().stream()
                .map(fence -> new Position(fence.row(), fence.col()))
                .toList());
        RoadMakingRoundDetailResponse.ProblemResult current = detail.problems().get(1);
        assertThat(current.answered()).isFalse();
        assertThat(current.submittedFences()).isNull();
    }

    @Test
    void 다른_사용자의_라운드나_없는_라운드의_상세는_404() {
        var start = service.startRound(userId, new StartAssessmentRoundRequest(3));
        Long otherUserId = userRepository.save(new UserEntity("b@gsm.hs.kr", "김철수", "1102", Role.USER, "1")).getId();

        assertThatThrownBy(() -> service.getRound(otherUserId, start.roundId()))
                .isInstanceOfSatisfying(RoadMakingException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(RoadMakingErrorCode.ROUND_NOT_FOUND));
        assertThatThrownBy(() -> service.getRound(userId, start.roundId() + 1000))
                .isInstanceOfSatisfying(RoadMakingException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(RoadMakingErrorCode.ROUND_NOT_FOUND));
    }

    /** 빈 칸에 요구 개수만큼 울타리를 놓는다 (정답 여부는 상관없음) */
    private SubmitRoadMakingAnswerRequest anyFences(RoadMakingProblemResponse problem) {
        Set<Position> occupied = new HashSet<>();
        for (Vehicle vehicle : problem.vehicles()) {
            occupied.add(vehicle.position());
        }
        for (Person person : problem.people()) {
            occupied.add(person.position());
        }
        List<FencePosition> fences = new ArrayList<>();
        for (int r = 0; r < problem.rows() && fences.size() < problem.minFenceCount(); r++) {
            for (int c = 0; c < problem.cols() && fences.size() < problem.minFenceCount(); c++) {
                if (!occupied.contains(new Position(r, c))) {
                    fences.add(new FencePosition(r, c));
                }
            }
        }
        return new SubmitRoadMakingAnswerRequest(fences);
    }

    private int balanceOf(Long user) {
        return coinAccountRepository.findByUserId(user).map(CoinAccount::getBalance).orElse(0);
    }
}
