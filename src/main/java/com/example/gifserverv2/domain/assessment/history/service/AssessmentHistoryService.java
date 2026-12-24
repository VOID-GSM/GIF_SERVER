package com.example.gifserverv2.domain.assessment.history.service;

import com.example.gifserverv2.domain.assessment.catchase.entity.CatChaseRound;
import com.example.gifserverv2.domain.assessment.catchase.repository.CatChaseRoundRepository;
import com.example.gifserverv2.domain.assessment.common.AssessmentType;
import com.example.gifserverv2.domain.assessment.history.dto.response.GetMyAssessmentsResponse;
import com.example.gifserverv2.domain.assessment.history.dto.response.GetMyAssessmentsResponse.Record;
import com.example.gifserverv2.domain.assessment.history.dto.response.GetMyAssessmentsResponse.RecordPage;
import com.example.gifserverv2.domain.assessment.history.dto.response.GetMyAssessmentsResponse.Summary;
import com.example.gifserverv2.domain.assessment.roadmaking.entity.RoadMakingRound;
import com.example.gifserverv2.domain.assessment.roadmaking.repository.RoadMakingRoundRepository;
import com.example.gifserverv2.domain.assessment.roadmaking.service.RoadMakingService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

@Service
@RequiredArgsConstructor
public class AssessmentHistoryService {

    private static final int DEFAULT_SIZE = 20;
    private static final int MAX_SIZE = 50;

    private static final Comparator<Record> LATEST_FIRST = Comparator
            .comparing(Record::playedAt, Comparator.nullsLast(Comparator.reverseOrder()))
            .thenComparing(Record::roundId, Comparator.reverseOrder());

    private final CatChaseRoundRepository catChaseRoundRepository;
    private final RoadMakingRoundRepository roadMakingRoundRepository;
    private final RoadMakingService roadMakingService;

    // 길 만들기 내 라운드 목록과 같게, 제한 시간이 지난 진행 중 라운드는 종료·코인 지급한 뒤 집계한다
    @Transactional
    public GetMyAssessmentsResponse getMyAssessments(Long userId, int page, int size) {
        roadMakingService.closeExpiredRound(userId, LocalDateTime.now());
        List<Record> catChase = catChaseRoundRepository.findAllByUserIdOrderByCreatedAtDesc(userId).stream()
                .map(AssessmentHistoryService::toRecord)
                .toList();
        List<Record> roadMaking = roadMakingRoundRepository.findAllByUserIdOrderByStartedAtDescIdDesc(userId).stream()
                .map(AssessmentHistoryService::toRecord)
                .toList();

        List<Record> all = new ArrayList<>(Stream.concat(catChase.stream(), roadMaking.stream()).toList());
        all.sort(LATEST_FIRST);

        return new GetMyAssessmentsResponse(summarize(catChase), summarize(roadMaking), page(all, page, size));
    }

    private static Record toRecord(CatChaseRound round) {
        return new Record(AssessmentType.CAT_CHASE, round.getId(), round.getQuestionCount(), round.getCorrectCount(),
                !round.isInProgress(), round.isCompleted(), round.getEarnedCoin(), round.getCreatedAt(),
                round.getFinishedAt());
    }

    private static Record toRecord(RoadMakingRound round) {
        return new Record(AssessmentType.ROAD_MAKING, round.getId(), round.getQuestionCount(), round.getSolvedCount(),
                !round.isInProgress(), round.isCompleted(), round.getEarnedCoin(), round.getStartedAt(),
                round.getFinishedAt());
    }

    static Summary summarize(List<Record> records) {
        Record best = records.stream()
                .filter(Record::completed)
                .max(Comparator.comparingInt(Record::correctCount)
                        .thenComparing(Record::questionCount, Comparator.reverseOrder()))
                .orElse(null);
        LocalDateTime lastPlayedAt = records.stream()
                .map(Record::playedAt)
                .filter(Objects::nonNull)
                .max(Comparator.naturalOrder())
                .orElse(null);
        int totalEarnedCoin = records.stream().mapToInt(Record::earnedCoin).sum();
        return new Summary(records.size(),
                best == null ? null : best.correctCount(),
                best == null ? null : best.questionCount(),
                lastPlayedAt,
                totalEarnedCoin);
    }

    // page 는 1부터. 범위를 벗어나면 가까운 값으로 보정한다
    static RecordPage page(List<Record> sorted, int page, int size) {
        int safePage = Math.max(page, 1);
        int safeSize = size < 1 ? DEFAULT_SIZE : Math.min(size, MAX_SIZE);
        long from = (long) (safePage - 1) * safeSize;
        if (from >= sorted.size()) {
            return new RecordPage(List.of(), sorted.size(), false);
        }
        int to = (int) Math.min(from + safeSize, sorted.size());
        return new RecordPage(List.copyOf(sorted.subList((int) from, to)), sorted.size(), to < sorted.size());
    }
}
