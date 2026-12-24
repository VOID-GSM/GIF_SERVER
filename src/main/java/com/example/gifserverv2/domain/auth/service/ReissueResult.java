package com.example.gifserverv2.domain.auth.service;

import com.example.gifserverv2.domain.auth.dto.response.CreateAccessTokenResponse;

/**
 * 재발급 결과. refreshToken 이 null 이면 유예 구간 재발급이라 쿠키를 바꾸지 않는다.
 */
public record ReissueResult(CreateAccessTokenResponse response, IssuedRefreshToken refreshToken) {
}
