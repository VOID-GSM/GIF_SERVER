package com.example.gifserverv2.domain.retrospective.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

@Schema(description = "활동 기록 댓글 목록")
public record GetRetrospectiveCommentPageResponse(
        @Schema(description = "댓글 목록 (최신순, 숨김·삭제 제외)")
        List<GetRetrospectiveCommentResponse> content,
        @Schema(description = "전체 댓글 수 (숨김·삭제 제외)", example = "42")
        long totalElements,
        @Schema(description = "다음 댓글이 더 있는지", example = "true")
        boolean hasNext,
        @Schema(description = "다음 요청의 `lastId`로 보낼 값. 더 없으면 null", example = "31", nullable = true)
        Long nextCursor
) {

    public static GetRetrospectiveCommentPageResponse of(List<GetRetrospectiveCommentResponse> content,
                                                         long totalElements, boolean hasNext) {
        Long nextCursor = hasNext ? content.get(content.size() - 1).id() : null;
        return new GetRetrospectiveCommentPageResponse(content, totalElements, hasNext, nextCursor);
    }
}
