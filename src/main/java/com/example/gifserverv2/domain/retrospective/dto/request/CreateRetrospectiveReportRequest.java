package com.example.gifserverv2.domain.retrospective.dto.request;

import com.example.gifserverv2.domain.retrospective.entity.CommentReportReason;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(description = "활동 기록 신고 요청")
public record CreateRetrospectiveReportRequest(
        @Schema(description = "신고 사유. SPAM(광고·도배) / ABUSE(욕설·비방) / SEXUAL(음란물) / PRIVACY(개인정보 노출) / OTHER(기타)", example = "ABUSE")
        @NotNull(message = "신고 사유를 선택해 주세요.")
        CommentReportReason reason,
        @Schema(description = "자세한 내용 (선택, 최대 200자)", example = "다른 학생의 개인정보가 들어 있습니다.", nullable = true)
        @Size(max = 200, message = "신고 내용은 200자를 초과할 수 없습니다.")
        String detail
) {}
