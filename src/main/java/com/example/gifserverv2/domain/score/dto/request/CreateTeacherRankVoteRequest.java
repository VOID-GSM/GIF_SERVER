package com.example.gifserverv2.domain.score.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

@Schema(description = "학년 단위 1·2·3등 투표 저장 요청. 보낸 값으로 그 학년의 내 투표를 통째로 바꾼다. null이 아닌 칸끼리 같은 팀은 안 되고, 셋 다 null이면 그 학년의 내 투표를 지운다")
public record CreateTeacherRankVoteRequest(
        @Schema(description = "학년 (1 또는 2)", example = "1")
        @NotNull(message = "학년은 필수입니다.")
        @Min(value = 1, message = "학년은 1 또는 2여야 합니다.")
        @Max(value = 2, message = "학년은 1 또는 2여야 합니다.")
        Integer grade,
        @Schema(description = "1등 팀 프로젝트 ID. null이면 1등을 고르지 않은 것으로 저장한다", example = "3", nullable = true)
        Long first,
        @Schema(description = "2등 팀 프로젝트 ID. null이면 2등을 고르지 않은 것으로 저장한다", example = "7", nullable = true)
        Long second,
        @Schema(description = "3등 팀 프로젝트 ID. null이면 3등을 고르지 않은 것으로 저장한다", example = "12", nullable = true)
        Long third
) {}
