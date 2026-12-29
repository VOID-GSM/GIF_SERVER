package com.example.gifserverv2.domain.auth.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(description = "외부 사용자 이름·휴대전화번호 입력 요청")
public record CreateExternalProfileRequest(
        @Schema(description = "이름. 앞뒤 공백은 제거해 저장한다", example = "홍길동")
        @NotBlank(message = "이름을 입력해 주세요.")
        @Size(max = 20, message = "이름은 20자 이하로 입력해 주세요.") String name,
        @Schema(description = "휴대전화번호. 숫자만 남기고 +82·+81은 0으로 바꿔 한국 01X 10~11자리 또는 일본 070·080·090 11자리인지 확인한다", example = "010-1234-5678")
        @NotBlank(message = "휴대전화번호를 입력해 주세요.")
        @Size(max = 20, message = "휴대전화번호 형식이 올바르지 않습니다.") String phone,
        @Schema(description = "약관 동의. true여야 한다", example = "true")
        @NotNull(message = "약관에 동의해야 합니다.")
        @AssertTrue(message = "약관에 동의해야 합니다.") Boolean agreedTerms,
        @Schema(description = "만 14세 이상 확인. true여야 한다", example = "true")
        @NotNull(message = "만 14세 이상만 가입할 수 있습니다.")
        @AssertTrue(message = "만 14세 이상만 가입할 수 있습니다.") Boolean over14
) {
}
