package com.example.gifserverv2.domain.score.service;

import com.example.gifserverv2.domain.score.dto.response.GetScoreSummaryResponse;
import com.example.gifserverv2.domain.score.repository.ScoreNoticeRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class JudgingWinnerService {

    private static final int LAST_WINNER_RANK = 3;

    private final ScoreNoticeRepository scoreNoticeRepository;
    private final ScoreNoticeSnapshotReader snapshotReader;
    private final TeacherRankVoteService teacherRankVoteService;

    /**
     * 학년의 심사 1·2·3등 팀(공동 순위 포함). 발표한 순위와 어긋나지 않게 마지막 성적 공지를 쓰고,
     * 공지에 그 학년 순위가 없으면(공지 전, #350 이전 형식) 실시간 순위 투표로 계산한다.
     * 표가 적으면 0점 팀도 3등 안에 들 수 있어 점수가 있는 팀만 담는다.
     */
    @Transactional(readOnly = true)
    public Set<Long> findWinnerProjectIds(int grade) {
        List<GetScoreSummaryResponse> announced = scoreNoticeRepository.findTopByOrderByPublishedAtDesc()
                .map(snapshotReader::read)
                .orElse(List.of())
                .stream()
                .filter(summary -> summary.grade() != null && summary.grade() == grade)
                .filter(summary -> summary.rank() != null && summary.totalScore() != null)
                .toList();
        if (!announced.isEmpty()) {
            return announced.stream()
                    .filter(summary -> isWinner(summary.rank(), summary.totalScore()))
                    .map(GetScoreSummaryResponse::projectId)
                    .collect(Collectors.toSet());
        }
        return teacherRankVoteService.rankProjectsInGrade(grade).stream()
                .filter(entry -> isWinner(entry.rank(), entry.tally().totalScore()))
                .map(entry -> entry.item().getId())
                .collect(Collectors.toSet());
    }

    private static boolean isWinner(int rank, int totalScore) {
        return rank <= LAST_WINNER_RANK && totalScore > 0;
    }
}
