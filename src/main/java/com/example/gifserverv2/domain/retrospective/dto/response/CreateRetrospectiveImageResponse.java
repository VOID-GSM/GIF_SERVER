package com.example.gifserverv2.domain.retrospective.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "본문 이미지 업로드 결과")
public record CreateRetrospectiveImageResponse(
        @Schema(description = "저장된 이미지 URL. 본문 마크다운에 ![설명](url)로 넣는다", example = "/files/retrospective/3f2b8c1e-0d5a-4e7b-9c1a-2b6f4d8e9a10.png")
        String url
) {}
