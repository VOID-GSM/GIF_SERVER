package com.example.gifserverv2.global.security;

import com.example.gifserverv2.domain.auth.controller.TermsAgreementController;
import com.example.gifserverv2.domain.auth.dto.response.CreateTermsAgreementResponse;
import com.example.gifserverv2.domain.user.entity.Role;
import com.example.gifserverv2.domain.user.service.TermsAgreementService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.mapping.JpaMetamodelMappingContext;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.Instant;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(TermsAgreementController.class)
@Import({SecurityConfig.class, TokenAuthenticationFilter.class})
class TermsAgreementAccessTest {

    private static final String PATH = "/api/auth/terms";
    private static final String BODY = "{\"agreedTerms\":true}";

    @Autowired MockMvc mockMvc;
    @MockitoBean JwtTokenProvider jwtTokenProvider;
    @MockitoBean JpaMetamodelMappingContext jpaMetamodelMappingContext;
    @MockitoBean TermsAgreementService termsAgreementService;

    @Test
    void 재학생은_약관_동의를_기록할_수_있다() throws Exception {
        when(termsAgreementService.agree(any()))
                .thenReturn(new CreateTermsAgreementResponse(true, Instant.parse("2026-12-27T03:00:00Z")));

        mockMvc.perform(post(PATH).with(as(Role.USER)).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.termsAgreed").value(true));
    }

    @Test
    void 관리자는_403이고_서비스를_부르지_않는다() throws Exception {
        mockMvc.perform(post(PATH).with(as(Role.ADMIN)).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isForbidden());
        verify(termsAgreementService, never()).agree(any());
    }

    @Test
    void 외부_사용자는_403이고_서비스를_부르지_않는다() throws Exception {
        mockMvc.perform(post(PATH).with(as(Role.EXTERNAL)).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isForbidden());
        verify(termsAgreementService, never()).agree(any());
    }

    @Test
    void 비로그인은_401이고_서비스를_부르지_않는다() throws Exception {
        mockMvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isUnauthorized());
        verify(termsAgreementService, never()).agree(any());
    }

    @Test
    void 동의하지_않으면_400이고_서비스를_부르지_않는다() throws Exception {
        for (String body : List.of("{\"agreedTerms\":false}", "{}")) {
            mockMvc.perform(post(PATH).with(as(Role.USER)).contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest());
        }
        verify(termsAgreementService, never()).agree(any());
    }

    private RequestPostProcessor as(Role role) {
        AuthenticatedUser principal = new AuthenticatedUser(1L, "user@test.com", "사용자", null, role, null, null, false, null);
        return authentication(new UsernamePasswordAuthenticationToken(
                principal, null, List.of(new SimpleGrantedAuthority("ROLE_" + role.name()))));
    }
}
