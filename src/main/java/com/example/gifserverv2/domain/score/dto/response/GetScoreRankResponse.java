package com.example.gifserverv2.domain.score.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "프로젝트 순위 (선생님 순위 투표 기준)")
public record GetScoreRankResponse(
        @Schema(description = "순위. 총점 → 1등 표 수 → 2등 표 수 순으로 비교하고 셋이 모두 같으면 같은 순위(다음 순위는 건너뜀). 총점이 같아도 순위가 다를 수 있다", example = "1")
        int rank,
        @Schema(description = "팀 이름", example = "VOID")
        String teamName,
        @Schema(description = "득표 총점 (1등 5점·2등 3점·3등 1점 합). 표가 없으면 0", example = "23")
        int totalScore
) {}
