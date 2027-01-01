package com.example.gifserverv2.domain.retrospective.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import org.springframework.data.domain.Page;

import java.util.List;

@Schema(description = "내가 좋아요한 활동 기록 목록 페이지")
public record GetMyLikedRetrospectivePageResponse(
        @Schema(description = "활동 기록 목록 (좋아요 누른 최신순)")
        List<GetMyLikedRetrospectiveResponse> content,
        @Schema(description = "전체 개수", example = "12")
        long totalElements,
        @Schema(description = "다음 페이지 존재 여부", example = "false")
        boolean hasNext
) {

    public static GetMyLikedRetrospectivePageResponse from(Page<GetMyLikedRetrospectiveResponse> page) {
        return new GetMyLikedRetrospectivePageResponse(page.getContent(), page.getTotalElements(), page.hasNext());
    }
}
