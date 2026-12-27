package com.example.gifserverv2.domain.award.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

@Schema(description = "인기상·워스트상 투표 설정 부분 수정 요청. 모든 필드는 선택이고, null(또는 생략)이면 기존 값을 유지한다")
public record PatchAwardSettingRequest(
        @Schema(description = "학생 투표 허용", example = "true", nullable = true)
        Boolean studentEnabled,
        @Schema(description = "선생님 투표 허용", example = "true", nullable = true)
        Boolean teacherEnabled,
        @Schema(description = "외부 사용자 투표 허용", example = "false", nullable = true)
        Boolean externalEnabled,
        @Schema(description = "워스트상 투표 사용", example = "false", nullable = true)
        Boolean worstEnabled,
        @Schema(description = "투표 시작 시각(서버 시각, KST). null이면 유지하며 지울 수는 없다", example = "2026-12-28T09:00:00", nullable = true)
        LocalDateTime startAt,
        @Schema(description = "투표 종료 시각(서버 시각, KST, 이 시각까지 포함). null이면 유지하며 지울 수는 없다", example = "2026-12-28T18:00:00", nullable = true)
        LocalDateTime endAt,
        @Schema(description = "인기상 결과 공개. 투표가 끝나기 전에 켜면 끝날 때까지 실시간 1위가 보인다", example = "false", nullable = true)
        Boolean popularPublished,
        @Schema(description = "워스트상 결과 공개. 투표가 끝나기 전에 켜면 끝날 때까지 실시간 1위가 보인다", example = "false", nullable = true)
        Boolean worstPublished,
        @Schema(description = "공개 결과에 득표수·득표율 표시", example = "false", nullable = true)
        Boolean showVoteCount
) {}
