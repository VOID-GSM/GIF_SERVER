package com.example.gifserverv2.domain.auth.service;

/**
 * 컨트롤러가 쿠키로 내려줄 refresh token 원문과 남은 유효 시간(초).
 */
public record IssuedRefreshToken(String value, long maxAgeSeconds) {
}
