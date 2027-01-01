package com.example.gifserverv2.domain.retrospective.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import org.springframework.data.domain.Page;

import java.util.List;

@Schema(description = "내가 활동 기록에 쓴 댓글 목록 페이지")
public record GetMyRetrospectiveCommentPageResponse(
        @Schema(description = "댓글 목록 (최신순, 숨김 포함, 삭제 제외)")
        List<GetMyRetrospectiveCommentResponse> content,
        @Schema(description = "전체 댓글 수", example = "12")
        long totalElements,
        @Schema(description = "다음 페이지 존재 여부", example = "false")
        boolean hasNext
) {

    public static GetMyRetrospectiveCommentPageResponse from(Page<GetMyRetrospectiveCommentResponse> page) {
        return new GetMyRetrospectiveCommentPageResponse(page.getContent(), page.getTotalElements(), page.hasNext());
    }
}
