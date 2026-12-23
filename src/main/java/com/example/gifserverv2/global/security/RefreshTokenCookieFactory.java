package com.example.gifserverv2.global.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

import java.util.Set;

@Component
public class RefreshTokenCookieFactory {

    public static final String COOKIE_NAME = "gif_refresh_token";
    private static final String PATH = "/api/auth";
    private static final Set<String> SAME_SITE_VALUES = Set.of("Strict", "Lax", "None");

    private final boolean secure;
    private final String sameSite;
    private final String domain;

    public RefreshTokenCookieFactory(
            @Value("${app.auth.refresh-cookie.secure:true}") boolean secure,
            @Value("${app.auth.refresh-cookie.same-site:None}") String sameSite,
            @Value("${app.auth.refresh-cookie.domain:}") String domain) {
        if (!SAME_SITE_VALUES.contains(sameSite)) {
            throw new IllegalStateException("app.auth.refresh-cookie.same-site must be one of " + SAME_SITE_VALUES + ": " + sameSite);
        }
        // 브라우저는 Secure 없는 SameSite=None 쿠키를 버린다. 운영에서 재발급이 조용히 전부 401이 되지 않게 기동을 막는다
        if ("None".equals(sameSite) && !secure) {
            throw new IllegalStateException("app.auth.refresh-cookie.same-site=None requires secure=true");
        }
        this.secure = secure;
        this.sameSite = sameSite;
        this.domain = domain == null ? "" : domain.trim();
    }

    public ResponseCookie create(String value, long maxAgeSeconds) {
        return builder(value).maxAge(maxAgeSeconds).build();
    }

    public ResponseCookie expire() {
        return builder("").maxAge(0).build();
    }

    private ResponseCookie.ResponseCookieBuilder builder(String value) {
        ResponseCookie.ResponseCookieBuilder builder = ResponseCookie.from(COOKIE_NAME, value)
                .httpOnly(true)
                .secure(secure)
                .sameSite(sameSite)
                .path(PATH);
        if (!domain.isEmpty()) {
            builder.domain(domain);
        }
        return builder;
    }
}
