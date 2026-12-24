package com.example.gifserverv2.global.security;

import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseCookie;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RefreshTokenCookieFactoryTest {

    @Test
    void 기본값은_HttpOnly_Secure_SameSite_None이고_Path는_api_auth다() {
        RefreshTokenCookieFactory factory = new RefreshTokenCookieFactory(true, "None", "");

        ResponseCookie cookie = factory.create("token-value", 1209600);

        assertThat(cookie.getName()).isEqualTo("gif_refresh_token");
        assertThat(cookie.getValue()).isEqualTo("token-value");
        assertThat(cookie.isHttpOnly()).isTrue();
        assertThat(cookie.isSecure()).isTrue();
        assertThat(cookie.getSameSite()).isEqualTo("None");
        assertThat(cookie.getPath()).isEqualTo("/api/auth");
        assertThat(cookie.getMaxAge().getSeconds()).isEqualTo(1209600);
        assertThat(cookie.getDomain()).isNull();
    }

    @Test
    void domain을_설정하면_쿠키에_붙는다() {
        RefreshTokenCookieFactory factory = new RefreshTokenCookieFactory(true, "Lax", " gsm.hs.kr ");

        assertThat(factory.create("v", 10).getDomain()).isEqualTo("gsm.hs.kr");
    }

    @Test
    void 삭제_쿠키는_같은_속성에_빈_값과_MaxAge_0이다() {
        RefreshTokenCookieFactory factory = new RefreshTokenCookieFactory(true, "None", "gsm.hs.kr");

        ResponseCookie cookie = factory.expire();

        assertThat(cookie.getValue()).isEmpty();
        assertThat(cookie.getMaxAge().getSeconds()).isZero();
        assertThat(cookie.getPath()).isEqualTo("/api/auth");
        assertThat(cookie.getDomain()).isEqualTo("gsm.hs.kr");
        assertThat(cookie.isSecure()).isTrue();
        assertThat(cookie.getSameSite()).isEqualTo("None");
    }

    @Test
    void SameSite_None인데_Secure가_꺼져_있으면_기동에_실패한다() {
        assertThatThrownBy(() -> new RefreshTokenCookieFactory(false, "None", ""))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void 로컬_http는_Secure_끄고_Lax로_쓸_수_있다() {
        RefreshTokenCookieFactory factory = new RefreshTokenCookieFactory(false, "Lax", "");

        assertThat(factory.create("v", 10).isSecure()).isFalse();
    }

    @Test
    void 허용하지_않는_SameSite_값이면_기동에_실패한다() {
        assertThatThrownBy(() -> new RefreshTokenCookieFactory(true, "none", ""))
                .isInstanceOf(IllegalStateException.class);
    }
}
