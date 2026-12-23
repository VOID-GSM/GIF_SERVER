package com.example.gifserverv2.domain.auth.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "accessToken 재발급 응답")
public record CreateAccessTokenResponse(
        @Schema(description = "새 accessToken. Authorization: Bearer 헤더로 보낸다", example = "eyJhbGciOiJIUzI1NiJ9...")
        String accessToken,
        @Schema(description = "accessToken 유효 시간(초)", example = "3600")
        long accessTokenExpiresIn) {
}
