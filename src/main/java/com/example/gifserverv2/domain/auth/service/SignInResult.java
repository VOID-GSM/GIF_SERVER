package com.example.gifserverv2.domain.auth.service;

import com.example.gifserverv2.domain.auth.dto.response.OAuthSignInResponse;

/**
 * 로그인 응답 본문과, 쿠키로 내려줄 refresh token.
 */
public record SignInResult(OAuthSignInResponse response, IssuedRefreshToken refreshToken) {

    public SignInResult withReturnTo(String returnTo) {
        return new SignInResult(response.withReturnTo(returnTo), refreshToken);
    }
}
