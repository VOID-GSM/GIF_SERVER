package com.example.gifserverv2.domain.score.dto.response;

import com.example.gifserverv2.domain.score.entity.TeacherRankVoteJpaEntity;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

@Schema(description = "내가 고른 학년별 1·2·3등")
public record GetTeacherRankVoteResponse(
        @Schema(description = "학년", example = "1")
        int grade,
        @Schema(description = "1등 팀 프로젝트 ID. 고르지 않았으면 null", example = "3", nullable = true)
        Long first,
        @Schema(description = "2등 팀 프로젝트 ID. 고르지 않았으면 null", example = "7", nullable = true)
        Long second,
        @Schema(description = "3등 팀 프로젝트 ID. 고르지 않았으면 null", example = "12", nullable = true)
        Long third
) {

    public static GetTeacherRankVoteResponse from(int grade, List<TeacherRankVoteJpaEntity> votes) {
        Long[] picks = new Long[3];
        for (TeacherRankVoteJpaEntity vote : votes) {
            picks[vote.getVoteRank() - 1] = vote.getProjectId();
        }
        return new GetTeacherRankVoteResponse(grade, picks[0], picks[1], picks[2]);
    }
}
