package com.example.gifserverv2.domain.award.service;

import com.example.gifserverv2.domain.award.dto.response.GetAwardResultEntryResponse;
import com.example.gifserverv2.domain.award.dto.response.GetAwardResultResponse;
import com.example.gifserverv2.domain.award.dto.response.GetAwardWinnerResponse;
import com.example.gifserverv2.domain.award.dto.response.GetAwardWinnersResponse;
import com.example.gifserverv2.domain.award.entity.AwardSettingJpaEntity;
import com.example.gifserverv2.domain.award.entity.AwardTieDecisionJpaEntity;
import com.example.gifserverv2.domain.award.entity.AwardType;
import com.example.gifserverv2.domain.award.entity.AwardVoteJpaEntity;
import com.example.gifserverv2.domain.award.entity.AwardWinnerSnapshotJpaEntity;
import com.example.gifserverv2.domain.award.exception.AwardException;
import com.example.gifserverv2.domain.award.repository.AwardSettingJpaRepository;
import com.example.gifserverv2.domain.award.repository.AwardTieDecisionJpaRepository;
import com.example.gifserverv2.domain.award.repository.AwardVoteJpaRepository;
import com.example.gifserverv2.domain.award.repository.AwardWinnerSnapshotJpaRepository;
import com.example.gifserverv2.domain.project.entity.Project;
import com.example.gifserverv2.domain.project.repository.ProjectRepository;
import com.example.gifserverv2.domain.score.dto.response.GetScoreSummaryResponse;
import com.example.gifserverv2.domain.score.repository.ScoreNoticeRepository;
import com.example.gifserverv2.domain.score.service.JudgingWinnerService;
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
import java.time.Clock;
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
    private final AwardTieDecisionJpaRepository tieDecisionRepository;
    private final ProjectRepository projectRepository;
    private final TeacherRankVoteService teacherRankVoteService;
    private final JudgingWinnerService judgingWinnerService;
    private final ScoreNoticeRepository scoreNoticeRepository;
    private final Clock clock;

    @Transactional(readOnly = true)
    public GetAwardResultResponse getResult(AuthenticatedUser user, AwardType type, Integer grade) {
        // 실시간 득표와 심사 점수는 아이디어 페스티벌 담당만 본다 (#426, #439)
        if (user.adminRole() != AdminRole.MASTER) {
            throw AwardException.resultForbidden();
        }
        int validGrade = AwardGrades.validate(grade);
        AwardRanking ranking = rank(type, validGrade);
        return buildResult(type, validGrade, ranking, findBaseWinners(loadSettingOrDefault(), type, validGrade, ranking));
    }

    /**
     * 이미 계산한 순위와 기본 수상팀으로 결과를 만든다. 권한·학년 검사는 호출한 쪽이 한다.
     * 수상팀·동점 팀·winner 표시는 모두 baseWinners 를 기준으로 쓴다.
     */
    public GetAwardResultResponse buildResult(AwardType type, int validGrade, AwardRanking ranking, BaseWinners baseWinners) {
        List<Long> tiedProjectIds = baseWinners.tiedProjectIds();
        Long decidedProjectId = tieDecisionRepository.findByTypeAndGrade(type, validGrade)
                .map(AwardTieDecisionJpaEntity::getProjectId)
                .filter(tiedProjectIds::contains)
                .orElse(null);
        List<Long> winners = decidedProjectId != null ? List.of(decidedProjectId) : baseWinners.projectIds();
        List<GetAwardResultEntryResponse> entries = ranking.entries().stream()
                .map(entry -> toResultEntry(ranking, entry, winners.contains(entry.item().getId())))
                .toList();
        return new GetAwardResultResponse(type, validGrade, ranking.totalVotes(), winners,
                ranking.decidedByJudging(), tiedProjectIds, decidedProjectId, entries);
    }

    /** 설정 행이 없으면 저장하지 않은 기본값(모두 꺼짐)을 돌려준다. 조회는 행을 만들지 않는다. */
    @Transactional(readOnly = true)
    public AwardSettingJpaEntity loadSettingOrDefault() {
        return settingRepository.findById(AwardSettingJpaEntity.SINGLETON_ID).orElseGet(AwardSettingJpaEntity::defaults);
    }

    /**
     * 인기상 결과는 성적 공지를 발행했고 결과를 공개했을 때 보이므로(getPublicWinners), 첫 공지와 공개 중 나중 시각을 공지 시각으로 본다.
     * 다른 설정을 저장하거나 성적 공지를 다시 발행해도 이 시각은 바뀌지 않는다.
     */
    @Transactional(readOnly = true)
    public AwardVotingStatus getVotingStatus(AwardSettingJpaEntity setting) {
        if (!setting.isPublished(AwardType.POPULAR)) {
            return new AwardVotingStatus(setting, null);
        }
        LocalDateTime publishedAt = setting.getPopularPublishedAt();
        LocalDateTime announcedAt = scoreNoticeRepository.findTopByPublishedAtIsNotNullOrderByPublishedAtAsc()
                .map(notice -> LocalDateTime.ofInstant(notice.getPublishedAt(), clock.getZone()))
                .map(noticedAt -> publishedAt != null && publishedAt.isAfter(noticedAt) ? publishedAt : noticedAt)
                .orElse(null);
        return new AwardVotingStatus(setting, announcedAt);
    }

    /**
     * 공개하지 않은 상은 null. 공개했으면 학년 1 → 2, 학년 안에서 projectId 순으로 수상팀만 담는다.
     * 확정했으면 확정할 때 저장한 수상팀(0팀이면 빈 목록)을, 확정하기 전이면 지금 값으로 계산한다.
     */
    @Transactional(readOnly = true)
    public List<GetAwardWinnerResponse> getPublishedWinners(AwardType type) {
        AwardSettingJpaEntity setting = loadSettingOrDefault();
        if (!setting.isPublished(type)) {
            return null;
        }
        boolean showVoteCount = setting.isShowVoteCount();
        List<GetAwardWinnerResponse> winners = setting.isWinnerFinalized(type)
                ? snapshotRepository.findByTypeOrderByGradeAscProjectIdAsc(type).stream()
                        .map(winner -> GetAwardWinnerResponse.from(winner, showVoteCount))
                        .toList()
                : computeWinners(type, showVoteCount);
        return applyTieDecisions(type, winners);
    }

    /**
     * 동점 결정을 반영하기 전의 수상팀. 확정했으면 확정한 그 학년 팀들(0팀이면 빈 목록)을,
     * 확정하기 전이면 지금 순위로 정한 수상팀을 projectId 순으로 돌려준다.
     */
    public BaseWinners findBaseWinners(AwardSettingJpaEntity setting, AwardType type, int grade, AwardRanking ranking) {
        if (!setting.isWinnerFinalized(type)) {
            return new BaseWinners(ranking.winnerProjectIds().stream().sorted().toList());
        }
        return new BaseWinners(snapshotRepository.findByTypeAndGradeOrderByProjectIdAsc(type, grade).stream()
                .map(AwardWinnerSnapshotJpaEntity::getProjectId)
                .toList());
    }

    /**
     * 동점 결정을 반영하기 전의 수상팀. findBaseWinners 로만 만들어, 확정 여부를 거치지 않은 목록이 결과에 들어가지 않게 한다.
     */
    public static final class BaseWinners {

        private final List<Long> projectIds;

        private BaseWinners(List<Long> projectIds) {
            this.projectIds = projectIds;
        }

        public List<Long> projectIds() {
            return projectIds;
        }

        /** MASTER 가 골라야 하는 동점 팀. 2팀 이상이면 그 팀들, 아니면 빈 목록이다. */
        public List<Long> tiedProjectIds() {
            return projectIds.size() > 1 ? projectIds : List.of();
        }
    }

    // 결정한 뒤 순위 투표 등으로 동점이 풀렸거나 정한 팀이 동점에서 빠졌으면 적용하지 않는다
    private List<GetAwardWinnerResponse> applyTieDecisions(AwardType type, List<GetAwardWinnerResponse> winners) {
        Map<Integer, Long> decisions = tieDecisionRepository.findByType(type).stream()
                .collect(Collectors.toMap(AwardTieDecisionJpaEntity::getGrade, AwardTieDecisionJpaEntity::getProjectId));
        Set<Integer> decidedGrades = winners.stream()
                .filter(winner -> winner.projectId().equals(decisions.get(winner.grade())))
                .map(GetAwardWinnerResponse::grade)
                .collect(Collectors.toSet());
        return winners.stream()
                .filter(winner -> !decidedGrades.contains(winner.grade())
                        || winner.projectId().equals(decisions.get(winner.grade())))
                .map(winner -> decidedGrades.contains(winner.grade()) ? winner.asSoleWinner() : winner)
                .toList();
    }

    /**
     * 확정하지 않았을 때만 지금 값을 저장하고 확정 시각을 남긴다. 설정 행을 잠근 트랜잭션에 합류한다.
     * 확정 여부는 확정 시각으로만 판단하므로, 확정 시각 없이 남은 수상팀은 지우고 다시 저장한다.
     */
    @Transactional
    public void snapshotWinnersIfAbsent(AwardSettingJpaEntity setting, AwardType type, LocalDateTime now) {
        if (setting.isWinnerFinalized(type)) {
            return;
        }
        snapshotRepository.deleteByType(type);
        List<AwardWinnerSnapshotJpaEntity> snapshot = computeWinners(type, true).stream()
                .map(winner -> AwardWinnerSnapshotJpaEntity.of(type, winner.grade(), winner.projectId(), winner.name(),
                        winner.teamName(), winner.logo(), winner.voteCount(), winner.voteRate(), winner.isTied(), now))
                .toList();
        snapshotRepository.saveAll(snapshot);
        setting.markWinnerFinalized(type, now);
    }

    @Transactional
    public void clearWinnerSnapshot(AwardSettingJpaEntity setting, AwardType type) {
        snapshotRepository.deleteByType(type);
        setting.clearWinnerFinalized(type);
    }

    private List<GetAwardWinnerResponse> computeWinners(AwardType type, boolean showVoteCount) {
        List<GetScoreSummaryResponse> announcedRanking = findAnnouncedRanking(type);
        List<GetAwardWinnerResponse> winners = new ArrayList<>();
        for (int grade : AwardGrades.ALL) {
            AwardRanking ranking = rank(type, grade, announcedRanking);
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
     * 득표 desc 로 순위를 매기고, 상이 심사를 반영하면(reflectsJudging) 선생님 순위 투표 결과를 이어서 비교한다.
     * 이때 심사 1·2·3등 팀은 순위는 그대로 두고 수상 대상에서만 빼며, 수상팀은 남은 팀에서 정한다 (#500).
     * 학년 대상에 없는 팀의 표는 세지 않는다. 투표자 유형 on/off 는 투표 가능 여부만 정하고 이미 받은 표는 센다.
     */
    @Transactional(readOnly = true)
    public AwardRanking rank(AwardType type, int grade) {
        return rank(type, grade, findAnnouncedRanking(type));
    }

    private List<GetScoreSummaryResponse> findAnnouncedRanking(AwardType type) {
        return type.reflectsJudging() ? judgingWinnerService.findAnnouncedRanking() : List.of();
    }

    private AwardRanking rank(AwardType type, int grade, List<GetScoreSummaryResponse> announcedRanking) {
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

        Map<Long, VoteTally> judging = type.reflectsJudging()
                ? teacherRankVoteService.tallyByProject(grade)
                : Map.of();
        Function<Project, VoteTally> tallyOf = p -> judging.getOrDefault(p.getId(), VoteTally.empty());
        Comparator<Project> byVotes = Comparator.comparingInt((Project p) -> voteCounts.getOrDefault(p.getId(), 0)).reversed();
        Comparator<Project> ranking = type.reflectsJudging()
                ? byVotes.thenComparing(tallyOf, VoteRanking.ORDER)
                : byVotes;
        List<RankedEntry<Project>> entries = VoteRanking.rankBy(projects, tallyOf, ranking, TIE_DISPLAY_ORDER);

        Set<Long> excluded = type.reflectsJudging()
                ? judgingWinnerService.findWinnerProjectIds(grade, announcedRanking, projects, judging)
                : Set.of();
        List<RankedEntry<Project>> eligible = entries.stream()
                .filter(entry -> !excluded.contains(entry.item().getId()))
                .filter(entry -> voteCounts.getOrDefault(entry.item().getId(), 0) > 0)
                .toList();
        Set<Long> winners = new LinkedHashSet<>();
        boolean decidedByJudging = false;
        if (!eligible.isEmpty()) {
            RankedEntry<Project> top = eligible.get(0);
            eligible.stream()
                    .filter(entry -> entry.rank() == top.rank())
                    .forEach(entry -> winners.add(entry.item().getId()));
            long topVoteGroupSize = eligible.stream()
                    .filter(entry -> byVotes.compare(entry.item(), top.item()) == 0)
                    .count();
            decidedByJudging = winners.size() < topVoteGroupSize;
        }

        return new AwardRanking(type, grade, totalVotes, entries, voteCounts, winners, excluded, decidedByJudging);
    }

    private static GetAwardResultEntryResponse toResultEntry(AwardRanking ranking, RankedEntry<Project> entry, boolean winner) {
        Project project = entry.item();
        int voteCount = ranking.voteCountOf(project.getId());
        boolean judged = ranking.type().reflectsJudging();
        VoteTally tally = entry.tally();
        return new GetAwardResultEntryResponse(
                entry.rank(),
                project.getId(),
                project.getName(),
                project.getTeamName(),
                voteCount,
                voteRate(voteCount, ranking.totalVotes()),
                winner,
                ranking.isTied(entry),
                ranking.isExcluded(project.getId()),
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
                ranking.winnerProjectIds().size() > 1);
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