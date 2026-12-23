package com.example.gifserverv2.domain.auth.service;

import com.example.gifserverv2.domain.auth.store.OAuthStateStore;
import com.example.gifserverv2.global.config.OAuthProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GoogleOAuthFlowServiceTest {

    // 열려 있지 않은 포트라 연결이 바로 거부된다
    private static final String UNREACHABLE = "http://127.0.0.1:1";

    @Mock AuthService authService;
    @Mock OAuthStateStore oauthStateStore;

    private GoogleOAuthFlowService service;

    @BeforeEach
    void setUp() {
        service = new GoogleOAuthFlowService(authService, oauthStateStore, new OAuthProperties());
        ReflectionTestUtils.setField(service, "clientId", "client");
        ReflectionTestUtils.setField(service, "tokenUri", UNREACHABLE + "/token");
        ReflectionTestUtils.setField(service, "userInfoUri", UNREACHABLE + "/userinfo");
        when(oauthStateStore.consume("state"))
                .thenReturn(Optional.of(new OAuthStateStore.LoginState("https://gif.example.com/callback", "verifier", null)));
    }

    @Test
    void Google과_통신하지_못하면_500이_아니라_502다() {
        assertThatThrownBy(() -> service.completeLogin("code", "state", null))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.BAD_GATEWAY));

        verify(authService, never()).signInWithGoogle(any(), any(), any());
    }
}
