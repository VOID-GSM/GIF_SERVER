package com.example.gifserverv2.global.security;

import com.example.gifserverv2.domain.retrospective.controller.MyRetrospectiveController;
import com.example.gifserverv2.domain.retrospective.service.MyRetrospectiveService;
import com.example.gifserverv2.domain.retrospective.service.RetrospectiveService;
import com.example.gifserverv2.domain.user.entity.AdminRole;
import com.example.gifserverv2.domain.user.entity.Role;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.mapping.JpaMetamodelMappingContext;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.List;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(MyRetrospectiveController.class)
@Import({SecurityConfig.class, TokenAuthenticationFilter.class})
class MyRetrospectiveAccessTest {

    @Autowired MockMvc mockMvc;
    @MockitoBean JwtTokenProvider jwtTokenProvider;
    @MockitoBean JpaMetamodelMappingContext jpaMetamodelMappingContext;
    @MockitoBean MyRetrospectiveService myRetrospectiveService;
    @MockitoBean RetrospectiveService retrospectiveService;

    @Test
    void 재학생과_선생님은_마이페이지_활동_기록_목록을_조회하고_페이지_값을_서비스에_넘긴다() throws Exception {
        for (RequestPostProcessor caller : List.of(as(Role.USER, null), as(Role.ADMIN, AdminRole.GENERAL_TEACHER))) {
            for (MockHttpServletRequestBuilder request : requests()) {
                mockMvc.perform(request.with(caller)).andExpect(status().isOk());
            }
        }
        mockMvc.perform(get("/api/users/me/retrospective-comments").param("page", "2").param("size", "5")
                .with(as(Role.USER, null))).andExpect(status().isOk());
        verify(myRetrospectiveService).getMyComments(1L, 2, 5);
        mockMvc.perform(get("/api/users/me/retrospective-comment-likes").param("page", "3").param("size", "7")
                .with(as(Role.USER, null))).andExpect(status().isOk());
        verify(myRetrospectiveService).getMyLikedComments(1L, 3, 7);
        mockMvc.perform(get("/api/users/me/retrospective-likes").param("page", "4").param("size", "9")
                .with(as(Role.USER, null))).andExpect(status().isOk());
        verify(retrospectiveService).getMyLikedList(1L, 4, 9);
    }

    @Test
    void 외부_사용자는_403이고_비로그인은_401이다() throws Exception {
        for (MockHttpServletRequestBuilder request : requests()) {
            mockMvc.perform(request).andExpect(status().isUnauthorized());
        }
        for (MockHttpServletRequestBuilder request : requests()) {
            mockMvc.perform(request.with(as(Role.EXTERNAL, null))).andExpect(status().isForbidden());
        }
        verifyNoInteractions(myRetrospectiveService, retrospectiveService);
    }

    private static List<MockHttpServletRequestBuilder> requests() {
        return List.of(get("/api/users/me/retrospective-comments"), get("/api/users/me/retrospective-comment-likes"),
                get("/api/users/me/retrospective-likes"));
    }

    private static RequestPostProcessor as(Role role, AdminRole adminRole) {
        return authentication(new UsernamePasswordAuthenticationToken(
                new AuthenticatedUser(1L, "user@gsm.hs.kr", "사용자", null, role, adminRole, null, false, null), null,
                List.of(new SimpleGrantedAuthority("ROLE_" + role.name()))));
    }
}
