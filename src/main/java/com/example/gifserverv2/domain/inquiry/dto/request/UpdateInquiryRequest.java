package com.example.gifserverv2.domain.inquiry.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.web.multipart.MultipartFile;

@Schema(description = "문의 수정 요청 (multipart/form-data). 보낸 값만 바뀌고 생략한 값은 유지된다")
public record UpdateInquiryRequest(
        @Schema(description = "제목", example = "로그인이 안 돼요")
        @Size(max = 100, message = "제목은 최대 100자까지 입력 가능합니다.")
        @Pattern(regexp = "(?s).*\\S.*", message = "제목은 비워 둘 수 없습니다.")
        String title,
        @Schema(description = "내용", example = "DataGSM 로그인 후 빈 화면이 나옵니다.")
        @Size(max = 1000, message = "내용은 최대 1000자까지 입력 가능합니다.")
        @Pattern(regexp = "(?s).*\\S.*", message = "내용은 비워 둘 수 없습니다.")
        String content,
        @Schema(description = "새 첨부 파일 (선택). 보내면 기존 파일을 교체", type = "string", format = "binary")
        MultipartFile file
) {}