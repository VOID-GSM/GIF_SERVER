package com.example.gifserverv2.domain.assessment.catchase.dto.response;

import com.example.gifserverv2.domain.assessment.catchase.entity.CatChaseQuestion;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

@Schema(description = "고양이 술래잡기 문항의 고양이 위치")
public record GetCatChaseCatsResponse(
        @Schema(description = "문항 ID", example = "51")
        Long questionId,
        @Schema(description = "고양이가 있는 칸 번호 (0~35), 항상 2개. [0] = 빨간 고양이, [1] = 파란 고양이. 이 칸마다 판단을 제출한다", example = "[14, 30]")
        List<Integer> catPositions
) {
    public static GetCatChaseCatsResponse from(CatChaseQuestion question) {
        return new GetCatChaseCatsResponse(question.getId(), List.copyOf(question.getCatPositions()));
    }
}
