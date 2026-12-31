package com.example.gifserverv2.domain.retrospective.dto.response;

import com.example.gifserverv2.domain.retrospective.entity.CommentReportReason;
import com.example.gifserverv2.domain.retrospective.entity.Retrospective;
import com.example.gifserverv2.domain.retrospective.entity.RetrospectiveReportJpaEntity;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Schema(description = "신고된 활동 기록 (VOID)")
public record GetReportedRetrospectiveResponse(
        @Schema(description = "활동 기록 ID", example = "15")
        Long id,
        @Schema(description = "제목", example = "Redis로 조회수 중복 막기")
        String title,
        @Schema(description = "본문 요약", example = "조회수가 새로고침마다 올라가는 문제를...")
        String summary,
        @Schema(description = "작성자 userId", example = "12")
        Long authorId,
        @Schema(description = "작성자 이름. 사용자를 찾을 수 없으면 null", example = "홍길동", nullable = true)
        String authorName,
        @Schema(description = "작성 일시", example = "2026-11-09T10:00:00")
        LocalDateTime createdAt,
        @Schema(description = "숨김 여부", example = "false")
        boolean hidden,
        @Schema(description = "신고 수", example = "2")
        int reportCount,
        @Schema(description = "신고 내역 (최신순)")
        List<Report> reports
) {

    @Schema(description = "활동 기록 신고 내역")
    public record Report(
            @Schema(description = "신고한 사용자 userId", example = "21")
            Long reporterId,
            @Schema(description = "신고한 사용자 이름. 사용자를 찾을 수 없으면 null", example = "김철수", nullable = true)
            String reporterName,
            @Schema(description = "신고 사유. SPAM / ABUSE / SEXUAL / PRIVACY / OTHER", example = "PRIVACY")
            CommentReportReason reason,
            @Schema(description = "자세한 내용. 쓰지 않았으면 null", example = "다른 학생의 개인정보가 들어 있습니다.", nullable = true)
            String detail,
            @Schema(description = "신고 시각 (UTC, ISO-8601)", example = "2026-12-31T02:00:00Z")
            Instant createdAt
    ) {}

    public static GetReportedRetrospectiveResponse from(Retrospective retrospective,
                                                        List<RetrospectiveReportJpaEntity> reports,
                                                        Map<Long, String> userNames) {
        return new GetReportedRetrospectiveResponse(retrospective.getId(), retrospective.getTitle(),
                retrospective.getSummary(), retrospective.getUserId(), userNames.get(retrospective.getUserId()),
                retrospective.getCreatedAt(), retrospective.isHidden(), reports.size(),
                reports.stream()
                        .map(r -> new Report(r.getReporterId(), userNames.get(r.getReporterId()),
                                r.getReason(), r.getDetail(), r.getCreatedAt()))
                        .toList());
    }
}
