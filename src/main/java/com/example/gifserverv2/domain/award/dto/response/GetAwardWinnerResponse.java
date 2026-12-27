package com.example.gifserverv2.domain.award.dto.response;

import com.example.gifserverv2.domain.award.entity.AwardWinnerSnapshotJpaEntity;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "공개된 인기상·워스트상 수상팀")
public record GetAwardWinnerResponse(
        @Schema(description = "학년", example = "1")
        int grade,
        @Schema(description = "프로젝트 ID", example = "12")
        Long projectId,
        @Schema(description = "프로젝트 이름", example = "GIF")
        String name,
        @Schema(description = "팀 이름", example = "VOID")
        String teamName,
        @Schema(description = "로고 URL. 없으면 null", example = "https://example.com/logo.png", nullable = true)
        String logo,
        @Schema(description = "득표수. 득표수 공개가 꺼져 있으면 null", example = "10", nullable = true)
        Integer voteCount,
        @Schema(description = "득표율(%). 득표수 공개가 꺼져 있으면 null", example = "33.3", nullable = true)
        Double voteRate,
        @Schema(description = "같은 학년 공동 수상인지. 동점에서 MASTER가 한 팀을 정했으면 false", example = "false")
        @JsonProperty("isTied")
        boolean isTied
) {

    public static GetAwardWinnerResponse from(AwardWinnerSnapshotJpaEntity winner, boolean showVoteCount) {
        return new GetAwardWinnerResponse(
                winner.getGrade(),
                winner.getProjectId(),
                winner.getName(),
                winner.getTeamName(),
                winner.getLogo(),
                showVoteCount ? winner.getVoteCount() : null,
                showVoteCount ? winner.getVoteRate() : null,
                winner.isTied());
    }

    public GetAwardWinnerResponse asSoleWinner() {
        return new GetAwardWinnerResponse(grade, projectId, name, teamName, logo, voteCount, voteRate, false);
    }
}
