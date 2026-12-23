package com.example.gifserverv2.domain.score.dto.response;

import com.example.gifserverv2.domain.score.entity.EvaluationPeriod;
import com.example.gifserverv2.domain.score.entity.ScoreCategory;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

@Schema(description = "평가(투표) 기간")
public record GetEvaluationPeriodResponse(
        @Schema(description = "평가 영역. MAJOR(전공) / REPORT(보고서) / SOCIAL(사회) / VOTE(순위 투표)", example = "VOTE")
        ScoreCategory category,
        @Schema(description = "시작 일시 (서버 시각)", example = "2026-12-28T00:00:00")
        LocalDateTime startDate,
        @Schema(description = "마감 일시 (서버 시각)", example = "2026-12-29T23:59:59")
        LocalDateTime endDate,
        @Schema(description = "지금 기간 안인지", example = "false")
        boolean isOpen,
        @Schema(description = "설정된 적이 없어 기본 기간(올해 12월 28일 00:00 ~ 12월 29일 23:59:59, VOTE는 12월 1일 00:00부터)인지", example = "true")
        boolean isDefault
) {

    public static GetEvaluationPeriodResponse of(EvaluationPeriod period, boolean isDefault, LocalDateTime now) {
        return new GetEvaluationPeriodResponse(period.getCategory(), period.getStartDate(), period.getEndDate(),
                period.isWithinPeriod(now), isDefault);
    }
}
