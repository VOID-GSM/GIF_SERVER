package com.example.gifserverv2.domain.award.dto.response;

import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

@Schema(description = "공개된 인기상·워스트상 수상팀")
public record GetAwardWinnersResponse(
        @ArraySchema(arraySchema = @Schema(description = "인기상 수상팀. 성적 공지 발행 전이거나 인기상 결과를 공개하지 않았으면 null, 공개했는데 수상팀이 없으면 빈 배열", nullable = true))
        List<GetAwardWinnerResponse> popular,
        @ArraySchema(arraySchema = @Schema(description = "워스트상 수상팀. 워스트상 결과를 공개하지 않았으면 null, 공개했는데 수상팀이 없으면 빈 배열", nullable = true))
        List<GetAwardWinnerResponse> worst
) {}
