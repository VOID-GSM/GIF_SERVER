package com.example.gifserverv2.domain.auth.dto.response;

import com.example.gifserverv2.domain.user.entity.ExternalProfileJpaEntity;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;

@Schema(description = "외부 사용자 이름·휴대전화번호 입력 결과")
public record CreateExternalProfileResponse(
        @Schema(description = "프로필 입력 여부. 항상 true", example = "true")
        boolean profileCompleted,
        @Schema(description = "저장한 이름(앞뒤 공백 제거)", example = "홍길동")
        String name,
        @Schema(description = "마스킹한 휴대전화번호", example = "010-****-5678")
        String maskedPhone,
        @Schema(description = "약관 동의 시각(UTC)", example = "2026-12-22T03:00:00Z")
        Instant termsAgreedAt
) {

    public static CreateExternalProfileResponse from(ExternalProfileJpaEntity profile, String maskedPhone) {
        return new CreateExternalProfileResponse(true, profile.getName(), maskedPhone, profile.getTermsAgreedAt());
    }
}
