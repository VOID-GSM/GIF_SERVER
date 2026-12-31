package com.example.gifserverv2.domain.score.service;

import com.example.gifserverv2.domain.project.entity.Project;
import com.example.gifserverv2.domain.score.dto.response.GetScoreSummaryResponse;
import com.example.gifserverv2.domain.score.entity.ScoreNotice;
import com.example.gifserverv2.domain.score.exception.ScoreException;
import com.example.gifserverv2.domain.score.repository.ScoreNoticeRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class JudgingWinnerService {

    private static final int LAST_WINNER_RANK = 3;

    private final ScoreNoticeRepository scoreNoticeRepository;
    private final ScoreNoticeSnapshotReader snapshotReader;

    /**
     * 마지막 성적 공지의 순위. 공지를 읽지 못하면 인기상 집계까지 멈추지 않도록 빈 목록을 돌려줘 실시간 순위를 쓰게 한다.
     */
    @Transactional(readOnly = true)
    public List<GetScoreSummaryResponse> findAnnouncedRanking() {
        return scoreNoticeRepository.findTopByOrderByPublishedAtDesc()
                .map(this::readRankedOrEmpty)
                .orElse(List.of());
    }

    private List<GetScoreSummaryResponse> readRankedOrEmpty(ScoreNotice notice) {
        try {
            return snapshotReader.readRanked(notice);
        } catch (ScoreException e) {
            log.error("Failed to parse score notice snapshot, falling back to live judging ranks: noticeId={}", notice.getId(), e);
            return List.of();
        }
    }

    /**
     * 학년의 심사 1·2·3등 팀(공동 순위 포함). 발표한 순위와 어긋나지 않게 마지막 성적 공지를 쓰고,
     * 공지에 그 학년 순위가 없으면(공지 전, #350 이전 형식) 실시간 순위 투표로 계산한다.
     * 공지 뒤에 그 학년에 들어온 팀은 발표한 심사 수상팀이 아니므로 다시 공지하기 전까지 빼지 않는다.
     * announcedRanking 은 findAnnouncedRanking 결과, projects·tallies 는 호출한 쪽이 이미 조회한 그 학년 값이다.
     * 표가 적으면 0점 팀도 3등 안에 들 수 있어 점수가 있는 팀만 담는다.
     */
    public Set<Long> findWinnerProjectIds(int grade, List<GetScoreSummaryResponse> announcedRanking,
                                          Collection<Project> projects, Map<Long, VoteTally> tallies) {
        List<GetScoreSummaryResponse> announced = announcedRanking.stream()
                .filter(summary -> summary.grade() == grade)
                .toList();
        if (!announced.isEmpty()) {
            return announced.stream()
                    .filter(summary -> isWinner(summary.rank(), summary.totalScore()))
                    .map(GetScoreSummaryResponse::projectId)
                    .collect(Collectors.toSet());
        }
        return VoteRanking.rank(projects,
                        project -> tallies.getOrDefault(project.getId(), VoteTally.empty()),
                        Comparator.comparing(Project::getId))
                .stream()
                .filter(entry -> isWinner(entry.rank(), entry.tally().totalScore()))
                .map(entry -> entry.item().getId())
                .collect(Collectors.toSet());
    }

    private static boolean isWinner(int rank, int totalScore) {
        return rank <= LAST_WINNER_RANK && totalScore > 0;
    }
}
