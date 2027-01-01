package com.example.gifserverv2.domain.retrospective.dto.response;

import com.example.gifserverv2.domain.retrospective.entity.Retrospective;
import com.example.gifserverv2.domain.retrospective.entity.RetrospectiveCommentJpaEntity;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;

@Schema(description = "내가 활동 기록에 쓴 댓글")
public record GetMyRetrospectiveCommentResponse(
        @Schema(description = "댓글 ID", example = "10")
        Long id,
        @Schema(description = "댓글 내용", example = "도움이 많이 됐어요!")
        String content,
        @Schema(description = "작성 시각 (UTC, ISO-8601)", example = "2026-12-31T01:23:45Z")
        Instant createdAt,
        @Schema(description = "관리자가 숨긴 댓글인지. 숨긴 댓글은 활동 기록 댓글 목록에 보이지 않는다", example = "false")
        boolean hidden,
        @Schema(description = "댓글 좋아요 수", example = "3")
        long likeCount,
        @Schema(description = "활동 기록 ID", example = "15")
        Long retrospectiveId,
        @Schema(description = "활동 기록 제목", example = "Redis로 조회수 중복 막기")
        String retrospectiveTitle
) {

    public static GetMyRetrospectiveCommentResponse from(RetrospectiveCommentJpaEntity comment, Retrospective retrospective,
                                                         long likeCount) {
        return new GetMyRetrospectiveCommentResponse(comment.getId(), comment.getContent(), comment.getCreatedAt(),
                comment.isHidden(), likeCount, retrospective.getId(), retrospective.getTitle());
    }
}
