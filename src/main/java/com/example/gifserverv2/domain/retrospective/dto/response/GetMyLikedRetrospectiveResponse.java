package com.example.gifserverv2.domain.retrospective.dto.response;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;

/** 활동 기록 목록 항목 필드를 그대로 펼쳐서 내려주고, 좋아요 누른 시각(likedAt)을 더한다. */
@Schema(description = "내가 좋아요한 활동 기록. 활동 기록 목록 항목 필드가 그대로 펼쳐지고 likedAt이 추가된다")
public record GetMyLikedRetrospectiveResponse(
        @JsonUnwrapped ListRetrospectiveResponse retrospective,
        @Schema(description = "좋아요 누른 시각 (UTC, ISO-8601)", example = "2026-12-31T02:00:00Z")
        Instant likedAt
) {
}
