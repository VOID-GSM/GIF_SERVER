package com.example.gifserverv2.domain.form.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

@Schema(description = "양식 수정 답변 요청")
public record UpdateSubmitAnswerRequest(
        @Schema(description = "항목 ID", example = "21")
        @NotNull(message = "항목 ID는 필수입니다.")
        Long fieldId,
        @Schema(description = "TEXT 항목 답변 (최대 10000자)", example = "기획을 마치고 개발을 시작했습니다.")
        @Size(max = 10000, message = "답변은 10000자를 초과할 수 없습니다.")
        String textAnswer,
        @Schema(description = "CALENDAR 항목 답변 (일정 목록)")
        List<UpdateSubmitRequest.@NotNull(message = "일정은 비워 둘 수 없습니다.") @Valid CalendarEventRequest> dateAnswer,
        @Schema(description = "FILE 항목 답변. 업로드 API가 돌려준 파일 경로")
        @Size(max = 255, message = "파일 경로는 255자 이하여야 합니다.")
        String filePath,
        @Schema(description = "파일 크기 (byte)")
        Long fileSize,
        @Schema(description = "원본 파일명", example = "보고서.pdf")
        @Size(max = 255, message = "파일명은 255자 이하여야 합니다.")
        String originalFileName
) {}
