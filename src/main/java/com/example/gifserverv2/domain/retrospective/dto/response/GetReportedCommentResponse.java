package com.example.gifserverv2.domain.retrospective.dto.response;

import com.example.gifserverv2.domain.retrospective.entity.CommentReportReason;
import com.example.gifserverv2.domain.retrospective.entity.RetrospectiveCommentJpaEntity;
import com.example.gifserverv2.domain.retrospective.entity.RetrospectiveCommentReportJpaEntity;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.List;
import java.util.Map;

@Schema(description = "신고된 활동 기록 댓글 (VOID)")
public record GetReportedCommentResponse(
        @Schema(description = "댓글 ID", example = "10")
        Long id,
        @Schema(description = "활동 기록 ID", example = "15")
        Long retrospectiveId,
        @Schema(description = "댓글 작성자 userId", example = "12")
        Long userId,
        @Schema(description = "댓글 작성자 이름 (작성 당시)", example = "홍길동")
        String authorName,
        @Schema(description = "댓글 내용", example = "정리가 잘 되어 있네요!")
        String content,
        @Schema(description = "댓글 작성 시각 (UTC, ISO-8601)", example = "2026-12-31T01:23:45Z")
        Instant createdAt,
        @Schema(description = "숨김 여부", example = "false")
        boolean hidden,
        @Schema(description = "신고 수", example = "2")
        int reportCount,
        @Schema(description = "신고 내역 (최신순)")
        List<CommentReport> reports
) {

    @Schema(description = "댓글 신고 내역")
    public record CommentReport(
            @Schema(description = "신고한 사용자 userId", example = "21")
            Long reporterId,
            @Schema(description = "신고한 사용자 이름. 사용자를 찾을 수 없으면 null", example = "홍길동", nullable = true)
            String reporterName,
            @Schema(description = "신고 사유. SPAM(광고·도배) / ABUSE(욕설·비방) / SEXUAL(음란물) / PRIVACY(개인정보 노출) / OTHER(기타)", example = "ABUSE")
            CommentReportReason reason,
            @Schema(description = "자세한 내용. 쓰지 않았으면 null", example = "특정 학생을 비방하는 댓글입니다.", nullable = true)
            String detail,
            @Schema(description = "신고 시각 (UTC, ISO-8601)", example = "2026-12-31T02:00:00Z")
            Instant createdAt
    ) {}

    public static GetReportedCommentResponse from(RetrospectiveCommentJpaEntity comment,
                                                  List<RetrospectiveCommentReportJpaEntity> reports,
                                                  Map<Long, String> reporterNames) {
        return new GetReportedCommentResponse(comment.getId(), comment.getRetrospectiveId(), comment.getUserId(),
                comment.getAuthorName(), comment.getContent(), comment.getCreatedAt(), comment.isHidden(), reports.size(),
                reports.stream()
                        .map(r -> new CommentReport(r.getReporterId(), reporterNames.get(r.getReporterId()),
                                r.getReason(), r.getDetail(), r.getCreatedAt()))
                        .toList());
    }
}
