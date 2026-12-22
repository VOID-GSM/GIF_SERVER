package com.example.gifserverv2.domain.score.dto.response;

import com.example.gifserverv2.domain.project.entity.Project;
import com.example.gifserverv2.domain.score.service.RankedEntry;
import com.example.gifserverv2.domain.score.service.VoteTally;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "학년별 순위 투표 결과")
public record GetVoteResultResponse(
        @Schema(description = "순위. 총점 → 1등 표 수 → 2등 표 수가 모두 같으면 같은 순위", example = "1")
        int rank,
        @Schema(description = "프로젝트 ID", example = "3")
        Long projectId,
        @Schema(description = "팀 이름", example = "VOID")
        String teamName,
        @Schema(description = "득표 총점 (1등 5점·2등 3점·3등 1점 합)", example = "23")
        int totalScore,
        @Schema(description = "1등 표 수", example = "3")
        int firstCount,
        @Schema(description = "2등 표 수", example = "2")
        int secondCount,
        @Schema(description = "3등 표 수", example = "2")
        int thirdCount,
        @Schema(description = "공동 순위 여부. 같은 순위의 다른 팀이 있으면 true", example = "false")
        boolean isTied
) {

    public static GetVoteResultResponse from(RankedEntry<Project> entry) {
        Project project = entry.item();
        VoteTally tally = entry.tally();
        return new GetVoteResultResponse(entry.rank(), project.getId(), project.getTeamName(),
                tally.totalScore(), tally.firstCount(), tally.secondCount(), tally.thirdCount(), entry.tied());
    }
}
