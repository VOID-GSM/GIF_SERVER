package com.example.gifserverv2.domain.award.dto.response;

import com.example.gifserverv2.domain.project.entity.Project;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "인기상·워스트상 후보 팀")
public record GetAwardCandidateResponse(
        @Schema(description = "프로젝트 ID", example = "12")
        Long projectId,
        @Schema(description = "프로젝트 이름", example = "GIF")
        String name,
        @Schema(description = "팀 이름", example = "VOID")
        String teamName,
        @Schema(description = "로고 URL. 없으면 null", example = "https://example.com/logo.png", nullable = true)
        String logo,
        @Schema(description = "저장된 한국어 AI 한 줄 요약. 아직 만들지 않았거나 설명 수정으로 지워졌으면 null(이 API는 요약을 새로 만들지 않는다)", example = "아이디어 페스티벌 운영 플랫폼", nullable = true)
        String summary,
        @Schema(description = "요청한 학년", example = "1")
        int grade,
        @Schema(description = "호출자가 이 팀 팀원이면 true. 선생님·외부 사용자는 항상 false", example = "false")
        @JsonProperty("isMyTeam")
        boolean isMyTeam
) {

    public static GetAwardCandidateResponse from(Project project, int grade, boolean isMyTeam) {
        return new GetAwardCandidateResponse(
                project.getId(),
                project.getName(),
                project.getTeamName(),
                project.getLogo(),
                project.getAiSummary(),
                grade,
                isMyTeam);
    }
}
