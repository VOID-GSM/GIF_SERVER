package com.example.gifserverv2.domain.award.dto.response;

import com.example.gifserverv2.domain.award.entity.AwardType;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

@Schema(description = "인기상·워스트상 투표 결과(관리자). 학년에서 빠진 팀에 들어간 표는 세지 않는다. 투표자 유형을 꺼도 이미 한 표는 센다")
public record GetAwardResultResponse(
        @Schema(description = "상 종류", example = "POPULAR")
        AwardType type,
        @Schema(description = "학년", example = "1")
        int grade,
        @Schema(description = "집계에 들어간 표 수", example = "30")
        int totalVotes,
        @Schema(description = "수상팀 프로젝트 ID. 투표가 끝나 수상팀을 확정했으면 그 팀들(0팀으로 확정했으면 빈 배열), 확정하기 전이면 지금 순위의 1위(인기상은 심사 1·2·3등을 뺀 팀 중 1위). 받을 팀이 없으면 빈 배열. 공동 수상이면 여러 개, 동점에서 MASTER가 정했으면 그 팀 하나", example = "[12]")
        List<Long> winnerProjectIds,
        @Schema(description = "인기상에서 수상 대상 팀의 최다 득표가 동점이었고 선생님 심사 결과로 수상팀이 정해졌으면 true. 워스트상은 항상 false", example = "false")
        boolean decidedByJudging,
        @Schema(description = "MASTER가 수상팀을 골라야 하는 동점 팀 프로젝트 ID(정한 뒤에도 그대로). 확정했으면 확정한 수상팀 기준. 동점이 아니면 빈 배열", example = "[12, 15]")
        List<Long> tiedProjectIds,
        @Schema(description = "동점에서 MASTER가 정한 수상팀 프로젝트 ID. 정하지 않았거나 동점이 아니면 null", example = "12", nullable = true)
        Long decidedProjectId,
        @Schema(description = "학년의 모든 후보(0표 포함), 순위 순")
        List<GetAwardResultEntryResponse> entries
) {}
