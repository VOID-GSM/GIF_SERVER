package com.example.gifserverv2.domain.ai.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "AI 도움받기 결과")
public record RetrospectiveAiResponse(
        @Schema(description = "결과 본문 마크다운", example = "## 문제\n새로고침할 때마다 조회수가 올라갔다.")
        String content,
        @Schema(description = "true면 오늘 같은 입력으로 만든 이전 결과를 돌려준 것이다(사용 횟수 차감 없음). 새로 받으려면 regenerate=true로 다시 요청한다", example = "false")
        boolean cached
) {}
