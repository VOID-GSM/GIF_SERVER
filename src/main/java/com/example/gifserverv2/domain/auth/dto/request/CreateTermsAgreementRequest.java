package com.example.gifserverv2.domain.auth.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;

@Schema(description = "재학생 약관 동의 요청")
public record CreateTermsAgreementRequest(
        @Schema(description = "서비스 이용약관·개인정보 처리방침 동의. true여야 한다", example = "true")
        @NotNull(message = "약관에 동의해야 합니다.")
        @AssertTrue(message = "약관에 동의해야 합니다.") Boolean agreedTerms
) {
}
