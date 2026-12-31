package com.example.gifserverv2.domain.engagement.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import org.springframework.data.domain.Page;

import java.util.List;

@Schema(description = "좋아요한 사람 목록")
public record GetLikeUserPageResponse(
        @Schema(description = "좋아요한 사람 (최근에 누른 순)")
        List<GetLikeUserResponse> content,
        @Schema(description = "좋아요한 사람 수", example = "12")
        long totalElements,
        @Schema(description = "다음 페이지 존재 여부", example = "false")
        boolean hasNext
) {
    public static GetLikeUserPageResponse of(List<GetLikeUserResponse> content, Page<?> page) {
        return new GetLikeUserPageResponse(content, page.getTotalElements(), page.hasNext());
    }
}
