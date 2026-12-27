package com.example.gifserverv2.domain.auth.service;

import com.example.gifserverv2.domain.auth.dto.response.CreateAccessTokenResponse;

public record ReissueResult(CreateAccessTokenResponse response, IssuedRefreshToken refreshToken) {
}
