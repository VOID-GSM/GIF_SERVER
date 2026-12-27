package com.example.gifserverv2.global.security;

import com.example.gifserverv2.domain.auth.controller.AuthController;
import com.example.gifserverv2.domain.auth.dto.response.OAuthSignInResponse;
import com.example.gifserverv2.domain.auth.service.AuthService;
import com.example.gifserverv2.domain.auth.service.DgOAuthFlowService;
import com.example.gifserverv2.domain.auth.service.GoogleOAuthFlowService;
import com.example.gifserverv2.domain.auth.service.IssuedRefreshToken;
import com.example.gifserverv2.domain.auth.service.RefreshTokenService;
import com.example.gifserverv2.domain.auth.service.SignInResult;
import com.example.gifserverv2.domain.auth.service.TeacherCodeSignInService;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.MalformedJwtException;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.mapping.JpaMetamodelMappingContext;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 이 클래스만 쓰는 컨텍스트가 캐시에 남아 전체 테스트 실행 시 힙이 부족해지지 않게 닫는다
@DirtiesContext
@WebMvcTest(AuthController.class)
@Import({SecurityConfig.class, TokenAuthenticationFilter.class, RefreshTokenCookieFactory.class})
class TeacherCodeSecurityTest {

    private static final String PATH = "/api/auth/teacher/code";
    private static final String BODY = "{\"code\":\"123456\",\"name\":\"김선생\"}";

    @Autowired MockMvc mockMvc;
    @MockitoBean JwtTokenProvider jwtTokenProvider;
    @MockitoBean AuthService authService;
    @MockitoBean DgOAuthFlowService dgOAuthFlowService;
    @MockitoBean GoogleOAuthFlowService googleOAuthFlowService;
    @MockitoBean TeacherCodeSignInService teacherCodeSignInService;
    @MockitoBean RefreshTokenService refreshTokenService;
    @MockitoBean JpaMetamodelMappingContext jpaMetamodelMappingContext;

    @BeforeEach
    void setUp() {
        OAuthSignInResponse response = new OAuthSignInResponse("jwt", 3600L, 1L, "t@gsm.hs.kr", "김선생", null, null,
                "ADMIN", "TEACHER", null, null, false, false, null, true, true, null);
        when(teacherCodeSignInService.signIn(anyString(), anyString(), any(), any()))
                .thenReturn(new SignInResult(response, new IssuedRefreshToken("new-refresh", 1_209_600L)));
    }

    @Test
    void 비로그인_인증번호_로그인은_허용되고_refresh_token_쿠키를_내려준다() throws Exception {
        mockMvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").value("jwt"))
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString(RefreshTokenCookieFactory.COOKIE_NAME + "=new-refresh")))
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("HttpOnly")));

        verify(teacherCodeSignInService).signIn(eq("123456"), eq("김선생"), anyString(), isNull());
    }

    @Test
    void 이전_refresh_token_쿠키를_서비스에_넘긴다() throws Exception {
        mockMvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content(BODY)
                        .cookie(new Cookie(RefreshTokenCookieFactory.COOKIE_NAME, "old-refresh")))
                .andExpect(status().isOk());

        verify(teacherCodeSignInService).signIn(eq("123456"), eq("김선생"), anyString(), eq("old-refresh"));
    }

    @Test
    void 만료된_토큰이_붙어도_인증번호_로그인은_401이_아니다() throws Exception {
        when(jwtTokenProvider.parseClaims(anyString())).thenThrow(new ExpiredJwtException(null, null, "expired"));

        mockMvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content(BODY)
                        .header("Authorization", "Bearer expired"))
                .andExpect(status().isOk());
    }

    @Test
    void 잘못된_토큰이_붙어도_인증번호_로그인은_401이_아니다() throws Exception {
        when(jwtTokenProvider.parseClaims(anyString())).thenThrow(new MalformedJwtException("bad"));

        mockMvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content(BODY)
                        .header("Authorization", "Bearer bad"))
                .andExpect(status().isOk());
    }

    @Test
    void 이름이_비어_있으면_서비스를_부르지_않고_400() throws Exception {
        mockMvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"123456\",\"name\":\" \"}"))
                .andExpect(status().isBadRequest());

        verify(teacherCodeSignInService, never()).signIn(any(), any(), any(), any());
    }

    @Test
    void 인증번호_로그인_경로의_GET은_열리지_않는다() throws Exception {
        mockMvc.perform(get(PATH)).andExpect(status().isUnauthorized());
    }
}
