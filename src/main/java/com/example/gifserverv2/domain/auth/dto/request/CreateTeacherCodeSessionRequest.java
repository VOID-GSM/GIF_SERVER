package com.example.gifserverv2.domain.auth.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(description = "선생님 인증번호 로그인 요청")
public record CreateTeacherCodeSessionRequest(
        @Schema(description = "선생님 공통 인증번호", example = "123456")
        @NotBlank(message = "인증번호를 입력해주세요.")
        @Size(max = 100, message = "인증번호가 너무 깁니다.")
        String code,

        @Schema(description = "선생님 이름. 앞뒤 공백은 지우고 연속 공백은 하나로 합친다", example = "김선생")
        @NotBlank(message = "이름을 입력해주세요.")
        @Size(max = 50, message = "이름은 50자 이하로 입력해주세요.")
        String name) {
}
