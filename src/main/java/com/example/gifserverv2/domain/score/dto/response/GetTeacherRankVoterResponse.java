package com.example.gifserverv2.domain.score.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

@Schema(description = "순위 투표 대상 선생님 한 명의 투표 여부")
public record GetTeacherRankVoterResponse(
        @Schema(description = "사용자 ID", example = "12")
        Long userId,
        @Schema(description = "선생님 이름. 표는 남아 있지만 사용자 정보를 찾을 수 없는 계정이면 null", example = "홍길동", nullable = true)
        String name,
        @Schema(description = "그 학년에 저장된 표가 하나라도 있으면 true", example = "true")
        boolean voted,
        @Schema(description = "그 학년 투표를 마지막으로 저장한 시각. voted가 false이면 null", example = "2026-12-15T14:03:21", nullable = true)
        LocalDateTime votedAt
) {
}
