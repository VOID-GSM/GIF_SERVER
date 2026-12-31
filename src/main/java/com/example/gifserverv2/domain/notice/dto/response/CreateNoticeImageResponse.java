package com.example.gifserverv2.domain.notice.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "공지 첨부 이미지 업로드 결과")
public record CreateNoticeImageResponse(
        @Schema(description = "업로드한 이미지 URL. 공지 작성 요청의 imageUrls에 넣는다", example = "https://api.gif.io.kr/files/notice/3f2a9c1e-7b4d-4e2a-9f10-2c8d5e6a7b90.png")
        String url
) {
}
