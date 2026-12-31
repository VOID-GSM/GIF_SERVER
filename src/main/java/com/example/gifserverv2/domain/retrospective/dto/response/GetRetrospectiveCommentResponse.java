package com.example.gifserverv2.domain.retrospective.dto.response;

import com.example.gifserverv2.domain.engagement.dto.response.CommentResponse;
import com.example.gifserverv2.domain.retrospective.entity.RetrospectiveCommentJpaEntity;
import com.example.gifserverv2.domain.user.entity.AccountType;
import com.example.gifserverv2.domain.user.entity.UserEntity;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;

@Schema(description = "활동 기록 댓글")
public record GetRetrospectiveCommentResponse(
        @Schema(description = "댓글 ID", example = "10")
        Long id,
        @Schema(description = "작성자")
        CommentResponse.Author author,
        @Schema(description = "댓글 내용", example = "정리가 잘 되어 있네요!")
        String content,
        @Schema(description = "작성 시각 (UTC, ISO-8601)", example = "2026-12-31T01:23:45Z")
        Instant createdAt,
        @Schema(description = "내가 쓴 댓글인지", example = "false")
        @JsonProperty("isMine")
        boolean isMine,
        @Schema(description = "댓글 좋아요 수", example = "3")
        long likeCount,
        @Schema(description = "내가 이 댓글에 좋아요를 눌렀는지", example = "false")
        boolean liked
) {

    /** @param author 작성자. 찾을 수 없으면 null */
    public static GetRetrospectiveCommentResponse from(RetrospectiveCommentJpaEntity comment, UserEntity author,
                                                       Long viewerId, long likeCount, boolean liked) {
        return new GetRetrospectiveCommentResponse(
                comment.getId(),
                new CommentResponse.Author(comment.getUserId(), comment.getAuthorName(),
                        author != null ? author.getDisplayProfileImageUrl() : null,
                        author != null ? AccountType.of(author) : null),
                comment.getContent(),
                comment.getCreatedAt(),
                comment.isOwnedBy(viewerId),
                likeCount,
                liked);
    }
}
