package com.example.gifserverv2.domain.retrospective.dto.response;

import com.example.gifserverv2.domain.engagement.dto.response.CommentResponse;
import com.example.gifserverv2.domain.retrospective.entity.Retrospective;
import com.example.gifserverv2.domain.retrospective.entity.RetrospectiveCommentJpaEntity;
import com.example.gifserverv2.domain.retrospective.entity.RetrospectiveCommentLikeJpaEntity;
import com.example.gifserverv2.domain.user.entity.AccountType;
import com.example.gifserverv2.domain.user.entity.UserEntity;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;

@Schema(description = "내가 좋아요한 활동 기록 댓글")
public record GetMyLikedRetrospectiveCommentResponse(
        @Schema(description = "댓글 ID", example = "10")
        Long commentId,
        @Schema(description = "댓글 내용", example = "도움이 많이 됐어요!")
        String content,
        @Schema(description = "댓글 작성 시각 (UTC, ISO-8601)", example = "2026-12-31T01:23:45Z")
        Instant createdAt,
        @Schema(description = "댓글 작성자. 활동 기록 댓글 목록의 작성자와 같은 형태")
        CommentResponse.Author author,
        @Schema(description = "댓글 좋아요 수", example = "3")
        long likeCount,
        @Schema(description = "좋아요 누른 시각 (UTC, ISO-8601)", example = "2026-12-31T02:00:00Z")
        Instant likedAt,
        @Schema(description = "활동 기록 ID", example = "15")
        Long retrospectiveId,
        @Schema(description = "활동 기록 제목", example = "Redis로 조회수 중복 막기")
        String retrospectiveTitle
) {

    /** @param author 댓글 작성자. 찾을 수 없으면 null */
    public static GetMyLikedRetrospectiveCommentResponse from(RetrospectiveCommentLikeJpaEntity like,
                                                              RetrospectiveCommentJpaEntity comment, UserEntity author,
                                                              Retrospective retrospective, long likeCount) {
        return new GetMyLikedRetrospectiveCommentResponse(
                comment.getId(),
                comment.getContent(),
                comment.getCreatedAt(),
                new CommentResponse.Author(comment.getUserId(), comment.getAuthorName(),
                        author != null ? author.getDisplayProfileImageUrl() : null,
                        author != null ? AccountType.of(author) : null),
                likeCount,
                like.getCreatedAt(),
                retrospective.getId(),
                retrospective.getTitle());
    }
}
