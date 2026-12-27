package com.example.gifserverv2.domain.award.dto.request;

import com.example.gifserverv2.domain.award.entity.AwardType;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

@Schema(description = "동점일 때 수상팀 결정 요청. 같은 상·학년에 이미 정한 팀이 있으면 바꾼다")
public record CreateAwardWinnerRequest(
        @Schema(description = "상 종류", example = "WORST")
        @NotNull(message = "상 종류는 필수입니다.")
        AwardType type,
        @Schema(description = "학년 (1 또는 2)", example = "1")
        @NotNull(message = "학년은 필수입니다.")
        @Min(value = 1, message = "학년은 1 또는 2여야 합니다.")
        @Max(value = 2, message = "학년은 1 또는 2여야 합니다.")
        Integer grade,
        @Schema(description = "수상팀으로 정할 프로젝트 ID. 결과의 `tiedProjectIds` 중 하나", example = "12")
        @NotNull(message = "프로젝트는 필수입니다.")
        Long projectId
) {}
