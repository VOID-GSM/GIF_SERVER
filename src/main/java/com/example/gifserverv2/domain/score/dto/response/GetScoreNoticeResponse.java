package com.example.gifserverv2.domain.score.dto.response;

import com.example.gifserverv2.domain.award.dto.response.GetAwardWinnerResponse;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;

@Schema(description = "성적 공지")
public record GetScoreNoticeResponse(
        @Schema(description = "공지 존재 여부", example = "true")
        boolean isPublished,
        @Schema(description = "공지 시각 (UTC). 공지가 없으면 null", example = "2026-12-30T01:00:00Z")
        Instant publishedAt,
        @Schema(description = "프로젝트별 순위 요약. #350 이후 공지는 학년 → 순위 순서, 그 이전 공지는 프로젝트 ID 순서. 공지가 없으면 빈 배열")
        List<GetScoreSummaryResponse> scores,
        @Schema(description = "인기상 수상팀(학년 1 → 2, 학년 안에서 프로젝트 ID 순). 득표 → 선생님 심사 총점 → 1등 표 → 2등 표 순으로 정하고 모두 같으면 공동 수상. MASTER가 공개하기 전에는 null, 공개했지만 표가 없으면 빈 배열(표가 없는 학년은 항목 없음). 성적 공지 유무와 독립. 득표수 공개가 꺼져 있으면 각 항목의 voteCount·voteRate는 null", nullable = true)
        List<GetAwardWinnerResponse> popular,
        @Schema(description = "워스트상 수상팀(학년 1 → 2, 학년 안에서 프로젝트 ID 순). 득표가 같으면 모두 수상. MASTER가 공개하기 전에는 null, 공개했지만 표가 없으면 빈 배열(표가 없는 학년은 항목 없음). 성적 공지 유무와 독립. 득표수 공개가 꺼져 있으면 각 항목의 voteCount·voteRate는 null", nullable = true)
        List<GetAwardWinnerResponse> worst
) {}
