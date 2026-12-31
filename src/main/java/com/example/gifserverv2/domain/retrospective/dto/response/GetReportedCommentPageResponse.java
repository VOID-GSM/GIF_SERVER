package com.example.gifserverv2.domain.retrospective.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import org.springframework.data.domain.Page;

import java.util.List;

@Schema(description = "신고된 활동 기록 댓글 목록 (VOID)")
public record GetReportedCommentPageResponse(
        @Schema(description = "신고된 댓글 (최근 신고순, 숨김 포함, 삭제 제외)")
        List<GetReportedCommentResponse> content,
        @Schema(description = "신고된 댓글 수", example = "4")
        long totalElements,
        @Schema(description = "다음 페이지 존재 여부", example = "false")
        boolean hasNext
) {

    public static GetReportedCommentPageResponse of(List<GetReportedCommentResponse> content, Page<?> page) {
        return new GetReportedCommentPageResponse(content, page.getTotalElements(), page.hasNext());
    }
}
