package com.example.gifserverv2.domain.project.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(description = "프로젝트 링크 수정 요청. 두 값 모두 보낸 값으로 덮어쓴다")
public record UpdateProjectLinkRequest(
        @Schema(description = "링크 제목", example = "GitHub")
        @NotBlank(message = "링크 제목은 필수입니다.")
        @Size(max = 50, message = "링크 제목은 50자 이하여야 합니다.")
        String title,
        @Schema(description = "링크 주소. http:// 또는 https://로 시작해야 한다", example = "https://github.com/VOID-GSM/GIF-server-v2")
        @NotBlank(message = "링크 주소는 필수입니다.")
        @Size(max = 500, message = "링크 주소는 500자 이하여야 합니다.")
        String url
) {}