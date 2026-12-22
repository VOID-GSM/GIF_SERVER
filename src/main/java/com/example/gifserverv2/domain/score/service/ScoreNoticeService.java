package com.example.gifserverv2.domain.score.service;

import com.example.gifserverv2.domain.award.dto.response.GetAwardWinnerResponse;
import com.example.gifserverv2.domain.award.entity.AwardType;
import com.example.gifserverv2.domain.award.service.AwardResultService;
import com.example.gifserverv2.domain.project.entity.Project;
import com.example.gifserverv2.domain.project.repository.ProjectRepository;
import com.example.gifserverv2.domain.push.entity.PushMessageTemplate;
import com.example.gifserverv2.domain.push.event.ScorePublishedEvent;
import com.example.gifserverv2.domain.score.dto.response.GetScoreNoticeResponse;
import com.example.gifserverv2.domain.score.dto.response.GetScoreSummaryResponse;
import com.example.gifserverv2.domain.score.dto.response.GetScoreRankResponse;
import com.example.gifserverv2.domain.score.entity.ScoreNotice;
import com.example.gifserverv2.domain.score.repository.ScoreNoticeRepository;
import com.example.gifserverv2.domain.user.entity.AdminRole;
import com.example.gifserverv2.domain.user.repository.UserRepository;
import com.example.gifserverv2.global.security.AuthenticatedUser;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.core.type.TypeReference;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class ScoreNoticeService {

    private static final int[] NOTICE_GRADES = {1, 2};

    private final ProjectRepository projectRepository;
    private final TeacherRankVoteService voteService;
    private final ScoreNoticeRepository scoreNoticeRepository;
    private final ObjectMapper objectMapper;
    private final ApplicationEventPublisher eventPublisher;
    private final UserRepository userRepository;
    private final AwardResultService awardResultService;


    @Transactional
    public void publish(AuthenticatedUser caller) {
        if (caller.adminRole() != AdminRole.MASTER) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "성적 공지 권한이 없습니다. (Master 선생님 전용)");
        }

        List<GetScoreSummaryResponse> summaries = new ArrayList<>();
        for (int grade : NOTICE_GRADES) {
            for (RankedEntry<Project> entry : voteService.rankProjectsInGrade(grade)) {
                summaries.add(toSummary(grade, entry));
            }
        }

        try {
            String snapshot = objectMapper.writeValueAsString(summaries);
            ScoreNotice notice = new ScoreNotice(true, Instant.now(), snapshot, caller.userId());
            ScoreNotice savedNotice = scoreNoticeRepository.save(notice);

            List<Long> allUserIds = userRepository.findAllUserIds();

            eventPublisher.publishEvent(new ScorePublishedEvent(
                    allUserIds,
                    PushMessageTemplate.SCORE_PUBLISHED.getTitle(),
                    PushMessageTemplate.SCORE_PUBLISHED.formatBody(),
                    PushMessageTemplate.SCORE_PUBLISHED.formatTargetUrl(),
                    PushMessageTemplate.SCORE_PUBLISHED.formatTag(savedNotice.getId())
            ));
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "공지 저장 중 오류가 발생했습니다.", e);
        }
    }

    @Transactional(readOnly = true)
    public GetScoreNoticeResponse getCurrentNotice() {
        List<GetAwardWinnerResponse> popular = awardResultService.getPublishedWinners(AwardType.POPULAR);
        List<GetAwardWinnerResponse> worst = awardResultService.getPublishedWinners(AwardType.WORST);
        return scoreNoticeRepository.findTopByOrderByPublishedAtDesc()
                .map(n -> {
                    try {
                        List<GetScoreSummaryResponse> summaries = objectMapper.readValue(n.getSnapshot(), new TypeReference<List<GetScoreSummaryResponse>>(){});
                        return new GetScoreNoticeResponse(true, n.getPublishedAt(), summaries, popular, worst);
                    } catch (Exception e) {
                        throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "공지 데이터 파싱 중 오류가 발생했습니다.", e);
                    }
                })
                .orElseGet(() -> new GetScoreNoticeResponse(false, null, List.of(), popular, worst));
    }

    @Transactional(readOnly = true)
    public List<GetScoreRankResponse> getRankByGradeAndRank(Integer grade, Integer targetRank) {
        List<Project> projects = (grade == null) ? projectRepository.findAll() : projectRepository.findByGrade(grade);

        if (projects.isEmpty()) {
            return List.of();
        }

        Map<Long, VoteTally> tallies = voteService.tallyByProject(grade);

        return VoteRanking.rank(projects,
                        p -> tallies.getOrDefault(p.getId(), VoteTally.empty()),
                        Comparator.comparing(Project::getId))
                .stream()
                .filter(entry -> targetRank == null || entry.rank() == targetRank)
                .map(entry -> new GetScoreRankResponse(entry.rank(), entry.item().getTeamName(), entry.tally().totalScore()))
                .toList();
    }

    private static GetScoreSummaryResponse toSummary(int grade, RankedEntry<Project> entry) {
        VoteTally tally = entry.tally();
        return new GetScoreSummaryResponse(
                entry.item().getId(),
                entry.item().getTeamName(),
                tally.totalScore(),
                tally.voteCount(),
                grade,
                entry.rank(),
                tally.totalScore(),
                tally.firstCount(),
                tally.secondCount(),
                tally.thirdCount(),
                entry.tied());
    }
}
