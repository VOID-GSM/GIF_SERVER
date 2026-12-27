package com.example.gifserverv2.domain.auth.dto.response;

import com.example.gifserverv2.domain.user.entity.UserEntity;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;

@Schema(description = "재학생 약관 동의 결과")
public record CreateTermsAgreementResponse(
        @Schema(description = "약관 동의 여부. 항상 true", example = "true")
        boolean termsAgreed,
        @Schema(description = "처음 동의한 시각(UTC). 이미 동의했으면 처음 동의한 시각을 그대로 돌려준다", example = "2026-12-27T03:00:00Z")
        Instant termsAgreedAt
) {

    public static CreateTermsAgreementResponse from(UserEntity user) {
        return new CreateTermsAgreementResponse(true, user.getTermsAgreedAt());
    }
}
