package com.example.gifserverv2.domain.retrospective.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import org.springframework.data.domain.Page;

import java.util.List;

@Schema(description = "신고된 활동 기록 목록 (VOID)")
public record GetReportedRetrospectivePageResponse(
        @Schema(description = "신고된 활동 기록 (최근 신고순, 숨김 포함)")
        List<GetReportedRetrospectiveResponse> content,
        @Schema(description = "신고된 활동 기록 수", example = "4")
        long totalElements,
        @Schema(description = "다음 페이지 존재 여부", example = "false")
        boolean hasNext
) {

    public static GetReportedRetrospectivePageResponse of(List<GetReportedRetrospectiveResponse> content, Page<?> page) {
        return new GetReportedRetrospectivePageResponse(content, page.getTotalElements(), page.hasNext());
    }
}
