package com.example.gifserverv2.domain.assessment.catchase.dto.response;

import com.example.gifserverv2.domain.assessment.catchase.entity.CatChaseQuestion;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

@Schema(description = "고양이 술래잡기 문항")
public record CatChaseQuestionResponse(
        @Schema(description = "문항 ID", example = "51")
        Long questionId,
        @Schema(description = "문항 순서 (1부터)", example = "1")
        int sequence,
        @Schema(description = "쥐가 있는 칸 번호 (0~35). 고양이 위치는 쥐를 보여 준 뒤 `/cats`로 따로 받는다", example = "[3, 14, 20]")
        List<Integer> mousePositions
) {
    public static CatChaseQuestionResponse from(CatChaseQuestion question) {
        return new CatChaseQuestionResponse(
                question.getId(),
                question.getSequence(),
                List.copyOf(question.getMousePositions())
        );
    }
}
