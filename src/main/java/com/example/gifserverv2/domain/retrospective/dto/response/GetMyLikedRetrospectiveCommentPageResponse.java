package com.example.gifserverv2.domain.retrospective.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import org.springframework.data.domain.Page;

import java.util.List;

@Schema(description = "내가 좋아요한 활동 기록 댓글 목록 페이지")
public record GetMyLikedRetrospectiveCommentPageResponse(
        @Schema(description = "댓글 목록 (좋아요 누른 최신순, 숨김·삭제 제외)")
        List<GetMyLikedRetrospectiveCommentResponse> content,
        @Schema(description = "전체 개수", example = "12")
        long totalElements,
        @Schema(description = "다음 페이지 존재 여부", example = "false")
        boolean hasNext
) {

    public static GetMyLikedRetrospectiveCommentPageResponse from(Page<GetMyLikedRetrospectiveCommentResponse> page) {
        return new GetMyLikedRetrospectiveCommentPageResponse(page.getContent(), page.getTotalElements(), page.hasNext());
    }
}
