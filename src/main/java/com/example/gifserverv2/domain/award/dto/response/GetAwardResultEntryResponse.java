package com.example.gifserverv2.domain.award.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "인기상·워스트상 결과의 팀별 항목")
public record GetAwardResultEntryResponse(
        @Schema(description = "순위. 같으면 같은 순위(1, 1, 3 방식)", example = "1")
        int rank,
        @Schema(description = "프로젝트 ID", example = "12")
        Long projectId,
        @Schema(description = "프로젝트 이름", example = "GIF")
        String name,
        @Schema(description = "팀 이름", example = "VOID")
        String teamName,
        @Schema(description = "득표수", example = "10")
        int voteCount,
        @Schema(description = "득표율(%). 소수 첫째 자리 반올림. 표가 없으면 0.0", example = "33.3")
        double voteRate,
        @Schema(description = "수상 여부. winnerProjectIds에 들어 있으면 true(확정한 수상팀이 있으면 순위와 다를 수 있다)", example = "true")
        @JsonProperty("isWinner")
        boolean isWinner,
        @Schema(description = "같은 순위 팀이 둘 이상인지. 심사 1·2·3등이라 빠진 팀과 순위가 같은 것은 세지 않는다", example = "false")
        @JsonProperty("isTied")
        boolean isTied,
        @Schema(description = "심사 1·2·3등이라 인기상 수상 대상에서 빠졌는지. 지금 심사 순위 기준이라 이미 확정한 수상팀에는 적용되지 않는다. 워스트상은 항상 false", example = "false")
        @JsonProperty("isExcludedByJudging")
        boolean isExcludedByJudging,
        @Schema(description = "동점 판정에 쓴 선생님 심사 총점. 워스트상이면 null", example = "23", nullable = true)
        Integer judgingTotalScore,
        @Schema(description = "선생님 심사 1등 표 수. 워스트상이면 null", example = "3", nullable = true)
        Integer judgingFirstCount,
        @Schema(description = "선생님 심사 2등 표 수. 워스트상이면 null", example = "2", nullable = true)
        Integer judgingSecondCount
) {}
