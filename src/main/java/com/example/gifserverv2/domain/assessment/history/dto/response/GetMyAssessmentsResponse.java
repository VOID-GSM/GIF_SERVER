package com.example.gifserverv2.domain.assessment.history.dto.response;

import com.example.gifserverv2.domain.assessment.common.AssessmentType;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;
import java.util.List;

@Schema(description = "마이페이지 역량검사 기록 요약")
public record GetMyAssessmentsResponse(
        @Schema(description = "고양이 술래잡기 요약")
        Summary catChase,
        @Schema(description = "길 만들기 요약")
        Summary roadMaking,
        @Schema(description = "최근 기록 (두 검사를 합쳐 시작 시각 최신순)")
        RecordPage recentRecords
) {

    @Schema(description = "검사 종류별 요약")
    public record Summary(
            @Schema(description = "응시 횟수 (진행 중·이탈 포함)", example = "5")
            int roundCount,
            @Schema(description = "최고 점수(끝까지 진행한 라운드 중 가장 많이 맞힌 문항 수). 완료한 라운드가 없으면 null", example = "9", nullable = true)
            Integer bestCorrectCount,
            @Schema(description = "최고 점수 라운드의 전체 문항 수. 완료한 라운드가 없으면 null", example = "10", nullable = true)
            Integer bestQuestionCount,
            @Schema(description = "최근 응시(시작) 시각. 응시 기록이 없으면 null", example = "2026-11-09T10:00:00", nullable = true)
            LocalDateTime lastPlayedAt,
            @Schema(description = "누적 획득 코인", example = "260")
            int totalEarnedCoin
    ) {
    }

    @Schema(description = "역량검사 기록 1건")
    public record Record(
            @Schema(description = "검사 종류", example = "CAT_CHASE")
            AssessmentType type,
            @Schema(description = "라운드 ID. 상세는 각 검사의 `GET /api/assessment/{cat-chase|road-making}/rounds/{roundId}`", example = "11")
            Long roundId,
            @Schema(description = "전체 문항 수", example = "10")
            int questionCount,
            @Schema(description = "맞힌 문항 수(점수)", example = "7")
            int correctCount,
            @Schema(description = "종료 여부 (완료·이탈 포함). false면 진행 중", example = "true")
            boolean finished,
            @Schema(description = "끝까지 진행했는지. 이탈이면 false", example = "true")
            boolean completed,
            @Schema(description = "지급된 코인", example = "90")
            int earnedCoin,
            @Schema(description = "시작 시각", example = "2026-11-09T10:00:00")
            LocalDateTime playedAt,
            @Schema(description = "종료 시각. 진행 중이면 null", example = "2026-11-09T10:03:32", nullable = true)
            LocalDateTime finishedAt
    ) {
    }

    @Schema(description = "최근 기록 페이지")
    public record RecordPage(
            @Schema(description = "기록 목록")
            List<Record> content,
            @Schema(description = "전체 기록 수", example = "8")
            long totalElements,
            @Schema(description = "다음 페이지 존재 여부", example = "false")
            boolean hasNext
    ) {
    }
}
