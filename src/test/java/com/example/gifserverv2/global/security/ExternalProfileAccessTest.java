package com.example.gifserverv2.global.security;

import com.example.gifserverv2.domain.auth.controller.ExternalProfileController;
import com.example.gifserverv2.domain.user.entity.Role;
import com.example.gifserverv2.domain.user.exception.ExternalProfileException;
import com.example.gifserverv2.domain.user.service.ExternalProfileService;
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

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ExternalProfileController.class)
@Import({SecurityConfig.class, TokenAuthenticationFilter.class})
class ExternalProfileAccessTest {

    private static final String PATH = "/api/auth/external/profile";
    private static final String BODY = """
            {"name":"홍길동","phone":"010-1234-5678","agreedTerms":true,"over14":true}""";

    @Autowired MockMvc mockMvc;
    @MockitoBean JwtTokenProvider jwtTokenProvider;
    @MockitoBean JpaMetamodelMappingContext jpaMetamodelMappingContext;
    @MockitoBean ExternalProfileService externalProfileService;

    @Test
    void 외부_사용자는_프로필을_입력할_수_있다() throws Exception {
        mockMvc.perform(post(PATH).with(as(Role.EXTERNAL)).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isCreated());
    }

    @Test
    void 재학생과_관리자는_403_ACCESS_DENIED이고_서비스를_부르지_않는다() throws Exception {
        for (Role role : List.of(Role.USER, Role.ADMIN)) {
            mockMvc.perform(post(PATH).with(as(role)).contentType(MediaType.APPLICATION_JSON).content(BODY))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value(AccessDeniedCode.ACCESS_DENIED.name()));
        }
        verify(externalProfileService, never()).create(any(), any());
    }

    @Test
    void 비로그인은_401이고_서비스를_부르지_않는다() throws Exception {
        mockMvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isUnauthorized());
        verify(externalProfileService, never()).create(any(), any());
    }

    @Test
    void 서비스의_NOT_EXTERNAL_USER는_403과_code로_나간다() throws Exception {
        when(externalProfileService.create(any(), any())).thenThrow(ExternalProfileException.notExternalUser());

        mockMvc.perform(post(PATH).with(as(Role.EXTERNAL)).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_EXTERNAL_USER"));
    }

    @Test
    void 같은_경로의_POST_외_메서드는_외부_사용자에게_열리지_않는다() throws Exception {
        mockMvc.perform(get(PATH).with(as(Role.EXTERNAL)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(AccessDeniedCode.EXTERNAL_USER_FORBIDDEN.name()));
    }

    private RequestPostProcessor as(Role role) {
        AuthenticatedUser principal = new AuthenticatedUser(1L, "user@test.com", "사용자", null, role, null, null, false, null);
        return authentication(new UsernamePasswordAuthenticationToken(
                principal, null, List.of(new SimpleGrantedAuthority("ROLE_" + role.name()))));
    }
}
