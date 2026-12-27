package com.example.gifserverv2.domain.award.service;

import com.example.gifserverv2.domain.award.dto.response.GetAwardResultEntryResponse;
import com.example.gifserverv2.domain.award.dto.response.GetAwardResultResponse;
import com.example.gifserverv2.domain.award.dto.response.GetAwardWinnerResponse;
import com.example.gifserverv2.domain.award.dto.response.GetAwardWinnersResponse;
import com.example.gifserverv2.domain.award.entity.AwardSettingJpaEntity;
import com.example.gifserverv2.domain.award.entity.AwardType;
import com.example.gifserverv2.domain.award.entity.AwardVoteJpaEntity;
import com.example.gifserverv2.domain.award.entity.AwardWinnerSnapshotJpaEntity;
import com.example.gifserverv2.domain.award.exception.AwardException;
import com.example.gifserverv2.domain.award.repository.AwardSettingJpaRepository;
import com.example.gifserverv2.domain.award.repository.AwardVoteJpaRepository;
import com.example.gifserverv2.domain.award.repository.AwardWinnerSnapshotJpaRepository;
import com.example.gifserverv2.domain.project.entity.Project;
import com.example.gifserverv2.domain.project.repository.ProjectRepository;
import com.example.gifserverv2.domain.score.repository.ScoreNoticeRepository;
import com.example.gifserverv2.domain.score.service.RankedEntry;
import com.example.gifserverv2.domain.score.service.TeacherRankVoteService;
import com.example.gifserverv2.domain.score.service.VoteRanking;
import com.example.gifserverv2.domain.score.service.VoteTally;
import com.example.gifserverv2.domain.user.entity.AdminRole;
import com.example.gifserverv2.global.security.AuthenticatedUser;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class AwardResultService {

    private static final Comparator<Project> TIE_DISPLAY_ORDER = Comparator.comparing(Project::getId);

    private final AwardVoteJpaRepository voteRepository;
    private final AwardSettingJpaRepository settingRepository;
    private final AwardWinnerSnapshotJpaRepository snapshotRepository;
    private final ProjectRepository projectRepository;
    private final TeacherRankVoteService teacherRankVoteService;
    private final ScoreNoticeRepository scoreNoticeRepository;

    @Transactional(readOnly = true)
    public GetAwardResultResponse getResult(AuthenticatedUser user, AwardType type, Integer grade) {
        // 실시간 득표와 심사 점수는 아이디어 페스티벌 담당만 본다 (#426, #439)
        if (user.adminRole() != AdminRole.MASTER) {
            throw AwardException.resultForbidden();
        }
        int validGrade = AwardGrades.validate(grade);
        AwardRanking ranking = rank(type, validGrade);

        List<GetAwardResultEntryResponse> entries = ranking.entries().stream()
                .map(entry -> toResultEntry(ranking, entry))
                .toList();
        List<Long> winners = ranking.entries().stream()
                .map(entry -> entry.item().getId())
                .filter(ranking::isWinner)
                .toList();
        return new GetAwardResultResponse(type, validGrade, ranking.totalVotes(), winners,
                ranking.decidedByJudging(), entries);
    }

    /**
     * 공개하지 않은 상은 null. 공개했으면 학년 1 → 2, 학년 안에서 projectId 순으로 수상팀만 담는다.
     * 공개할 때 저장한 수상팀을 보여 주고, 저장한 것이 없으면(#449 배포 전에 공개했거나 수상팀이 없으면) 지금 값으로 계산한다.
     */
    @Transactional(readOnly = true)
    public List<GetAwardWinnerResponse> getPublishedWinners(AwardType type) {
        AwardSettingJpaEntity setting = settingRepository.findById(AwardSettingJpaEntity.SINGLETON_ID)
                .orElseGet(AwardSettingJpaEntity::defaults);
        if (!setting.isPublished(type)) {
            return null;
        }
        boolean showVoteCount = setting.isShowVoteCount();
        List<AwardWinnerSnapshotJpaEntity> snapshot = snapshotRepository.findByTypeOrderByGradeAscProjectIdAsc(type);
        if (!snapshot.isEmpty()) {
            return snapshot.stream()
                    .map(winner -> GetAwardWinnerResponse.from(winner, showVoteCount))
                    .toList();
        }
        return computeWinners(type, showVoteCount);
    }

    /** 공개하는 순간의 수상팀을 저장한다. 설정 저장 트랜잭션에 합류한다. */
    @Transactional
    public void snapshotWinners(AwardType type, LocalDateTime now) {
        snapshotRepository.deleteByType(type);
        List<AwardWinnerSnapshotJpaEntity> snapshot = computeWinners(type, true).stream()
                .map(winner -> AwardWinnerSnapshotJpaEntity.of(type, winner.grade(), winner.projectId(), winner.name(),
                        winner.teamName(), winner.logo(), winner.voteCount(), winner.voteRate(), winner.isTied(), now))
                .toList();
        snapshotRepository.saveAll(snapshot);
    }

    /** 공개를 끄면 저장한 수상팀을 지운다. 다시 공개하면 그때 값으로 새로 저장한다. */
    @Transactional
    public void clearWinnerSnapshot(AwardType type) {
        snapshotRepository.deleteByType(type);
    }

    private List<GetAwardWinnerResponse> computeWinners(AwardType type, boolean showVoteCount) {
        List<GetAwardWinnerResponse> winners = new ArrayList<>();
        for (int grade : AwardGrades.ALL) {
            AwardRanking ranking = rank(type, grade);
            ranking.entries().stream()
                    .filter(entry -> ranking.isWinner(entry.item().getId()))
                    .sorted(Comparator.comparing(entry -> entry.item().getId()))
                    .map(entry -> toWinner(ranking, entry, showVoteCount))
                    .forEach(winners::add);
        }
        return winners;
    }

    /**
     * 외부 사용자에게도 보여 주는 수상팀. 성적 공지(GET /api/score/notice)와 같은 규칙으로, 인기상은 성적 공지를 발행한 뒤에만 보인다.
     */
    @Transactional(readOnly = true)
    public GetAwardWinnersResponse getPublicWinners() {
        List<GetAwardWinnerResponse> popular = scoreNoticeRepository.findTopByOrderByPublishedAtDesc().isPresent()
                ? getPublishedWinners(AwardType.POPULAR)
                : null;
        return new GetAwardWinnersResponse(popular, getPublishedWinners(AwardType.WORST));
    }

    /**
     * 득표 desc 로 순위를 매기고, 상이 심사 결과로 동점을 가르면(tieBreakByJudging) 선생님 순위 투표 결과를 이어서 비교한다.
     * 학년 대상에 없는 팀의 표는 세지 않는다. 투표자 유형 on/off 는 투표 가능 여부만 정하고 이미 받은 표는 센다.
     */
    @Transactional(readOnly = true)
    public AwardRanking rank(AwardType type, int grade) {
        List<Project> projects = projectRepository.findByGrade(grade);
        Set<Long> projectIds = projects.stream().map(Project::getId).collect(Collectors.toSet());

        Map<Long, Integer> voteCounts = new HashMap<>();
        int totalVotes = 0;
        for (AwardVoteJpaEntity vote : voteRepository.findByTypeAndGrade(type, grade)) {
            if (projectIds.contains(vote.getProjectId())) {
                voteCounts.merge(vote.getProjectId(), 1, Integer::sum);
                totalVotes++;
            }
        }

        Map<Long, VoteTally> judging = type.tieBreakByJudging()
                ? teacherRankVoteService.tallyByProject(grade)
                : Map.of();
        Function<Project, VoteTally> tallyOf = p -> judging.getOrDefault(p.getId(), VoteTally.empty());
        Comparator<Project> byVotes = Comparator.comparingInt((Project p) -> voteCounts.getOrDefault(p.getId(), 0)).reversed();
        Comparator<Project> ranking = type.tieBreakByJudging()
                ? byVotes.thenComparing(tallyOf, VoteRanking.ORDER)
                : byVotes;
        List<RankedEntry<Project>> entries = VoteRanking.rankBy(projects, tallyOf, ranking, TIE_DISPLAY_ORDER);

        Set<Long> winners = new LinkedHashSet<>();
        if (totalVotes > 0) {
            entries.stream()
                    .filter(entry -> entry.rank() == 1)
                    .forEach(entry -> winners.add(entry.item().getId()));
        }

        int topVotes = voteCounts.values().stream().mapToInt(Integer::intValue).max().orElse(0);
        long topVoteGroupSize = projects.stream()
                .filter(p -> voteCounts.getOrDefault(p.getId(), 0) == topVotes)
                .count();
        boolean decidedByJudging = type.tieBreakByJudging()
                && topVotes > 0
                && topVoteGroupSize > 1
                && winners.size() < topVoteGroupSize;

        return new AwardRanking(type, grade, totalVotes, entries, voteCounts, winners, decidedByJudging);
    }

    private static GetAwardResultEntryResponse toResultEntry(AwardRanking ranking, RankedEntry<Project> entry) {
        Project project = entry.item();
        int voteCount = ranking.voteCountOf(project.getId());
        boolean judged = ranking.type().tieBreakByJudging();
        VoteTally tally = entry.tally();
        return new GetAwardResultEntryResponse(
                entry.rank(),
                project.getId(),
                project.getName(),
                project.getTeamName(),
                voteCount,
                voteRate(voteCount, ranking.totalVotes()),
                ranking.isWinner(project.getId()),
                entry.tied(),
                judged ? tally.totalScore() : null,
                judged ? tally.firstCount() : null,
                judged ? tally.secondCount() : null);
    }

    private static GetAwardWinnerResponse toWinner(AwardRanking ranking, RankedEntry<Project> entry, boolean showVoteCount) {
        Project project = entry.item();
        int voteCount = ranking.voteCountOf(project.getId());
        return new GetAwardWinnerResponse(
                ranking.grade(),
                project.getId(),
                project.getName(),
                project.getTeamName(),
                project.getLogo(),
                showVoteCount ? voteCount : null,
                showVoteCount ? voteRate(voteCount, ranking.totalVotes()) : null,
                entry.tied());
    }

    private static double voteRate(int voteCount, int totalVotes) {
        if (totalVotes == 0) {
            return 0.0;
        }
        return BigDecimal.valueOf(voteCount * 100L)
                .divide(BigDecimal.valueOf(totalVotes), 1, RoundingMode.HALF_UP)
                .doubleValue();
    }
}