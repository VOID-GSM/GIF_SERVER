package com.example.gifserverv2.domain.score.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "공지 시점의 프로젝트 순위 요약. #350부터 선생님 순위 투표 결과 기준")
public record GetScoreSummaryResponse(
        @Schema(description = "프로젝트 ID", example = "1")
        Long projectId,
        @Schema(description = "팀 이름", example = "VOID")
        String teamName,
        @Schema(description = "득표 방식(#350)부터는 totalScore와 같다. 이전 공지는 선생님 총점 평균", example = "23.0", deprecated = true)
        double averageScore,
        @Schema(description = "득표 방식(#350)부터는 이 팀에 표를 준 선생님 수. 이전 공지는 채점한 선생님 수", example = "7", deprecated = true)
        int scoreCount,
        @Schema(description = "학년. #350 이전 공지에서는 null", example = "1", nullable = true)
        Integer grade,
        @Schema(description = "학년 내 순위. 총점 → 1등 표 수 → 2등 표 수가 모두 같으면 같은 순위. #350 이전 공지에서는 null", example = "1", nullable = true)
        Integer rank,
        @Schema(description = "득표 총점 (1등 5점·2등 3점·3등 1점 합). #350 이전 공지에서는 null", example = "23", nullable = true)
        Integer totalScore,
        @Schema(description = "1등 표 수. #350 이전 공지에서는 null", example = "3", nullable = true)
        Integer firstCount,
        @Schema(description = "2등 표 수. #350 이전 공지에서는 null", example = "2", nullable = true)
        Integer secondCount,
        @Schema(description = "3등 표 수. #350 이전 공지에서는 null", example = "2", nullable = true)
        Integer thirdCount,
        @Schema(description = "공동 순위 여부. #350 이전 공지에서는 null", example = "false", nullable = true)
        Boolean isTied
) {}
