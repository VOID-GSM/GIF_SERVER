package com.example.gifserverv2.domain.assessment.roadmaking.service;

import com.example.gifserverv2.domain.assessment.common.AssessmentReward;
import com.example.gifserverv2.domain.assessment.common.dto.StartAssessmentRoundRequest;
import com.example.gifserverv2.domain.assessment.ranking.dto.AssessmentRankingResponse;
import com.example.gifserverv2.domain.assessment.ranking.service.AssessmentRankingCalculator;
import com.example.gifserverv2.domain.assessment.ranking.service.AssessmentRecord;
import com.example.gifserverv2.domain.assessment.roadmaking.dto.request.FencePosition;
import com.example.gifserverv2.domain.assessment.roadmaking.dto.response.RoadMakingProblemResponse;
import com.example.gifserverv2.domain.assessment.roadmaking.dto.response.RoadMakingRoundDetailResponse;
import com.example.gifserverv2.domain.assessment.roadmaking.dto.response.RoadMakingRoundResultResponse;
import com.example.gifserverv2.domain.assessment.roadmaking.dto.response.RoadMakingRoundSummaryResponse;
import com.example.gifserverv2.domain.assessment.roadmaking.dto.response.StartRoadMakingRoundResponse;
import com.example.gifserverv2.domain.assessment.roadmaking.dto.request.SubmitRoadMakingAnswerRequest;
import com.example.gifserverv2.domain.assessment.roadmaking.dto.response.SubmitRoadMakingAnswerResponse;
import com.example.gifserverv2.domain.assessment.roadmaking.dto.response.SubmitRoadMakingAnswerResponse.VehicleResult;
import com.example.gifserverv2.domain.assessment.roadmaking.entity.RoadMakingProblem;
import com.example.gifserverv2.domain.assessment.roadmaking.entity.RoadMakingRound;
import com.example.gifserverv2.domain.assessment.roadmaking.entity.RoundStatus;
import com.example.gifserverv2.domain.assessment.roadmaking.exception.RoadMakingErrorCode;
import com.example.gifserverv2.domain.assessment.roadmaking.exception.RoadMakingException;
import com.example.gifserverv2.domain.assessment.roadmaking.model.Board;
import com.example.gifserverv2.domain.assessment.roadmaking.model.Position;
import com.example.gifserverv2.domain.assessment.roadmaking.model.Trace;
import com.example.gifserverv2.domain.assessment.roadmaking.repository.RoadMakingProblemRepository;
import com.example.gifserverv2.domain.assessment.roadmaking.repository.RoadMakingRoundRepository;
import com.example.gifserverv2.domain.assessment.roadmaking.service.ProblemGenerator.GeneratedProblem;
import com.example.gifserverv2.domain.coin.service.CoinService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class RoadMakingService {
    private static final Duration TIME_LIMIT = Duration.ofMinutes(5);

    private static final Duration GRACE = Duration.ofSeconds(2);

    private final RoadMakingRoundRepository roundRepository;
    private final RoadMakingProblemRepository problemRepository;
    private final ProblemGenerator problemGenerator;
    private final BoardMapper boardMapper;
    private final CoinService coinService;
    private final AssessmentRankingCalculator rankingCalculator;

    @Transactional
    public StartRoadMakingRoundResponse startRound(Long userId, StartAssessmentRoundRequest request) {
        LocalDateTime now = LocalDateTime.now();

        Optional<RoadMakingRound> active =
                roundRepository.findFirstByUserIdAndStatus(userId, RoundStatus.IN_PROGRESS);
        if (active.isPresent()) {
            RoadMakingRound round = active.get();
            if (round.isExpired(now)) {
                closeExpiredRound(round, now);
            } else if (round.getQuestionCount() == request.questionCount()) {
                RoadMakingProblem current = findCurrentProblem(round);
                return StartRoadMakingRoundResponse.of(round, toProblemResponse(current), now);
            } else {
                // 다른 문항 수로 다시 시작하면 진행 중이던 라운드는 직접 종료한 것과 같이 이탈로 처리한다 (#262)
                round.abandon(now);
            }
        }

        RoadMakingRound round = roundRepository.save(
                RoadMakingRound.start(userId, request.questionCount(), now, TIME_LIMIT));
        RoadMakingProblem first = issueProblem(round, now);
        return StartRoadMakingRoundResponse.of(round, toProblemResponse(first), now);
    }

    @Transactional(noRollbackFor = RoadMakingException.class)
    public RoadMakingProblemResponse getCurrentProblem(Long userId, Long roundId) {
        LocalDateTime now = LocalDateTime.now();
        RoadMakingRound round = getOwnedRound(userId, roundId);

        if (!round.isInProgress()) {
            throw new RoadMakingException(RoadMakingErrorCode.ROUND_ALREADY_FINISHED);
        }
        if (round.isExpired(now)) {
            closeExpiredRound(round, now);
            throw new RoadMakingException(RoadMakingErrorCode.ROUND_TIME_OVER);
        }
        return toProblemResponse(findCurrentProblem(round));
    }

    @Transactional
    public SubmitRoadMakingAnswerResponse submit(Long userId, Long roundId, Long problemId, SubmitRoadMakingAnswerRequest request) {
        LocalDateTime now = LocalDateTime.now();
        RoadMakingRound round = getOwnedRound(userId, roundId);

        if (!round.isInProgress()) {
            throw new RoadMakingException(RoadMakingErrorCode.ROUND_ALREADY_FINISHED);
        }
        if (round.isExpired(now.minus(GRACE))) {
            closeExpiredRound(round, now);
            return SubmitRoadMakingAnswerResponse.timeOver(round, RoadMakingRoundResultResponse.from(round));
        }

        RoadMakingProblem problem = problemRepository.findByIdAndRoundId(problemId, roundId)
                .orElseThrow(() -> new RoadMakingException(RoadMakingErrorCode.PROBLEM_NOT_FOUND));
        if (problem.isAnswered()) {
            throw new RoadMakingException(RoadMakingErrorCode.PROBLEM_ALREADY_SOLVED);
        }

        Board board = boardMapper.fromJson(problem.getBoardJson());
        boolean[][] fence = toFenceGrid(board, problem.getMinFenceCount(), request.fences());

        PathSimulator simulator = new PathSimulator(board);
        List<VehicleResult> results = board.vehicles().stream()
                .map(vehicle -> {
                    Trace trace = simulator.trace(vehicle, fence);
                    return new VehicleResult(vehicle.color(), trace.path(), trace.reached());
                })
                .toList();
        boolean correct = results.stream().allMatch(VehicleResult::reached);

        // 한 문항은 한 번만 응답할 수 있고, 맞히든 틀리든 다음 문항으로 넘어간다
        problem.increaseAttempt();
        String submittedFences = boardMapper.toFencesJson(request.fences().stream()
                .map(position -> new Position(position.row(), position.col()))
                .toList());
        if (correct) {
            problem.markSolved(now, submittedFences);
            round.markSolved();
        } else {
            problem.markWrong(submittedFences);
            round.markWrong();
        }

        if (round.isAllAnswered()) {
            completeRound(round, now);
            return SubmitRoadMakingAnswerResponse.of(correct, round, results, null,
                    RoadMakingRoundResultResponse.from(round));
        }

        RoadMakingProblem next = issueProblem(round, now);
        return SubmitRoadMakingAnswerResponse.of(correct, round, results, toProblemResponse(next), null);
    }

    @Transactional
    public RoadMakingRoundResultResponse finishRound(Long userId, Long roundId) {
        LocalDateTime now = LocalDateTime.now();
        RoadMakingRound round = getOwnedRound(userId, roundId);
        if (round.isInProgress()) {
            if (round.isExpired(now)) {
                closeExpiredRound(round, now);
            } else {
                // 모든 문항을 풀기 전에 직접 종료하면 이탈로 보고 코인을 지급하지 않는다
                round.abandon(now);
            }
        }
        return RoadMakingRoundResultResponse.from(round);
    }

    /** 내 라운드 목록 (최신순). 제한 시간이 지난 진행 중 라운드는 종료 처리한 뒤 보여 준다 */
    @Transactional
    public List<RoadMakingRoundSummaryResponse> getMyRounds(Long userId) {
        closeExpiredRound(userId, LocalDateTime.now());
        return roundRepository.findAllByUserIdOrderByStartedAtDescIdDesc(userId).stream()
                .map(RoadMakingRoundSummaryResponse::from)
                .toList();
    }

    /**
     * 제한 시간이 지난 진행 중 라운드가 있으면 종료 처리한다. 응답한 문항이 있으면 완료·코인 지급, 없으면 이탈.
     * 조회 경로에서 부르므로 만료된 라운드가 있을 때만 PK 로 잠그고 다시 확인한다 (#397)
     */
    @Transactional
    public void closeExpiredRound(Long userId, LocalDateTime now) {
        for (Long roundId : roundRepository.findExpiredRoundIds(userId, RoundStatus.IN_PROGRESS, now)) {
            roundRepository.findByIdAndUserId(roundId, userId)
                    .filter(round -> round.isInProgress() && round.isExpired(now))
                    .ifPresent(round -> closeExpiredRound(round, now));
        }
    }

    /** 내 라운드 상세. 본인 라운드가 아니거나 없으면 404 */
    @Transactional
    public RoadMakingRoundDetailResponse getRound(Long userId, Long roundId) {
        LocalDateTime now = LocalDateTime.now();
        RoadMakingRound round = getOwnedRound(userId, roundId);
        if (round.isInProgress() && round.isExpired(now)) {
            closeExpiredRound(round, now);
        }
        List<RoadMakingRoundDetailResponse.ProblemResult> problems = problemRepository.findAllByRoundIdOrderBySequenceAsc(roundId).stream()
                .map(problem -> RoadMakingRoundDetailResponse.ProblemResult.of(
                        problem,
                        boardMapper.fromJson(problem.getBoardJson()),
                        problem.getSubmittedFencesJson() == null ? null : boardMapper.fencesFromJson(problem.getSubmittedFencesJson())))
                .toList();
        return RoadMakingRoundDetailResponse.of(round, problems);
    }

    @Transactional(readOnly = true)
    public AssessmentRankingResponse getRanking(Long userId, int questionCount, int limit) {
        AssessmentRankingCalculator.validateQuestionCount(questionCount);
        List<AssessmentRecord> records = roundRepository.findAllByCompletedTrueAndQuestionCount(questionCount).stream()
                .map(round -> new AssessmentRecord(
                        round.getUserId(),
                        round.getSolvedCount(),
                        round.getQuestionCount(),
                        Duration.between(round.getStartedAt(), round.getFinishedAt()).getSeconds(),
                        round.getFinishedAt(),
                        round.getEarnedCoin()))
                .toList();
        return rankingCalculator.rank(questionCount, records, userId, limit);
    }

    /**
     * 제한 시간 종료: 한 문항 이상 응답했으면 끝까지 진행한 것으로 보고, 하나도 풀지 않았으면 이탈로 본다.
     * (방치만으로 기본 코인을 받는 것을 막기 위함)
     */
    private void closeExpiredRound(RoadMakingRound round, LocalDateTime now) {
        if (round.getAnsweredCount() > 0) {
            completeRound(round, now);
        } else {
            round.abandon(now);
        }
    }

    /** 전 문항 응답 또는 제한 시간 종료로 끝까지 진행한 라운드: 코인 지급 */
    private void completeRound(RoadMakingRound round, LocalDateTime now) {
        round.complete(now);
        if (round.isCoinRewarded()) {
            return;
        }
        int coin = round.calculateCoin();
        // 하루 상한을 넘긴 라운드는 지급하지 않고 지급 표시도 하지 않아 earnedCoin 이 0 으로 남는다 (#399)
        if (coin > 0 && reachedDailyRewardLimit(round.getUserId(), now)) {
            return;
        }
        coinService.earn(round.getUserId(), coin);
        round.markCoinRewarded();
    }

    private boolean reachedDailyRewardLimit(Long userId, LocalDateTime now) {
        LocalDateTime startOfDay = now.toLocalDate().atStartOfDay();
        return roundRepository.countRewardedRounds(userId, startOfDay, startOfDay.plusDays(1))
                >= AssessmentReward.DAILY_REWARDED_ROUND_LIMIT;
    }

    private RoadMakingRound getOwnedRound(Long userId, Long roundId) {
        return roundRepository.findByIdAndUserId(roundId, userId)
                .orElseThrow(() -> new RoadMakingException(RoadMakingErrorCode.ROUND_NOT_FOUND));
    }

    private RoadMakingProblem findCurrentProblem(RoadMakingRound round) {
        // 다음 문항은 이전 문항에 응답한 뒤에만 발급되므로, 가장 최근 문항이 현재 문항이다
        return problemRepository.findFirstByRoundIdOrderBySequenceDesc(round.getId())
                .filter(problem -> !problem.isAnswered())
                .orElseThrow(() -> new RoadMakingException(RoadMakingErrorCode.PROBLEM_NOT_FOUND));
    }

    private RoadMakingProblem issueProblem(RoadMakingRound round, LocalDateTime now) {
        GeneratedProblem generated = problemGenerator.generate(round.getSolvedCount());
        return problemRepository.save(RoadMakingProblem.issue(
                round,
                round.getAnsweredCount() + 1,
                generated.minFenceCount(),
                boardMapper.toJson(generated.board()),
                now
        ));
    }

    private RoadMakingProblemResponse toProblemResponse(RoadMakingProblem problem) {
        return RoadMakingProblemResponse.of(problem, boardMapper.fromJson(problem.getBoardJson()));
    }

    private boolean[][] toFenceGrid(Board board, int requiredCount, List<FencePosition> fences) {
        if (fences.size() != requiredCount) {
            throw new RoadMakingException(RoadMakingErrorCode.INVALID_FENCE_COUNT);
        }
        boolean[][] grid = new boolean[board.rows()][board.cols()];
        for (FencePosition fence : fences) {
            Position position = new Position(fence.row(), fence.col());
            if (!board.inBounds(position)
                    || board.isOccupied(position)
                    || grid[position.row()][position.col()]) {
                throw new RoadMakingException(RoadMakingErrorCode.INVALID_FENCE_POSITION);
            }
            grid[position.row()][position.col()] = true;
        }
        return grid;
    }
}
