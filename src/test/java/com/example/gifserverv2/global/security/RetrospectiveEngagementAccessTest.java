package com.example.gifserverv2.global.security;

import com.example.gifserverv2.domain.retrospective.service.RetrospectiveLikeUserService;
import com.example.gifserverv2.domain.retrospective.controller.AdminRetrospectiveCommentController;
import com.example.gifserverv2.domain.retrospective.controller.RetrospectiveEngagementController;
import com.example.gifserverv2.domain.retrospective.service.AdminRetrospectiveCommentService;
import com.example.gifserverv2.domain.retrospective.service.RetrospectiveCommentService;
import com.example.gifserverv2.domain.retrospective.service.RetrospectiveLikeService;
import com.example.gifserverv2.domain.user.entity.AdminRole;
import com.example.gifserverv2.domain.user.entity.Role;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.List;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest({RetrospectiveEngagementController.class, AdminRetrospectiveCommentController.class})
@Import({SecurityConfig.class, TokenAuthenticationFilter.class})
class RetrospectiveEngagementAccessTest {

    @Autowired MockMvc mockMvc;
    @MockitoBean JwtTokenProvider jwtTokenProvider;
    @MockitoBean JpaMetamodelMappingContext jpaMetamodelMappingContext;
    @MockitoBean RetrospectiveLikeService likeService;
    @MockitoBean RetrospectiveLikeUserService likeUserService;
    @MockitoBean RetrospectiveCommentService commentService;
    @MockitoBean AdminRetrospectiveCommentService adminService;

    @Test
    void 재학생과_선생님은_댓글_좋아요_신고를_쓸_수_있다() throws Exception {
        for (RequestPostProcessor caller : List.of(as(Role.USER, null), as(Role.ADMIN, AdminRole.GENERAL_TEACHER))) {
            for (MockHttpServletRequestBuilder request : userRequests()) {
                mockMvc.perform(request.with(caller)).andExpect(status().is2xxSuccessful());
            }
        }
        verify(commentService).deleteComment(1L, false, 15L, 10L);
        verify(commentService).deleteComment(1L, true, 15L, 10L);
    }

    @Test
    void 외부_사용자는_403이고_비로그인은_401이다() throws Exception {
        for (MockHttpServletRequestBuilder request : userRequests()) {
            mockMvc.perform(request).andExpect(status().isUnauthorized());
        }
        for (MockHttpServletRequestBuilder request : userRequests()) {
            mockMvc.perform(request.with(as(Role.EXTERNAL, null))).andExpect(status().isForbidden());
        }
        verifyNoInteractions(likeService, commentService, likeUserService);
    }

    @Test
    void 신고_관리는_학생과_외부_사용자를_막고_호출한_계정을_서비스에_넘긴다() throws Exception {
        for (MockHttpServletRequestBuilder request : adminRequests()) {
            mockMvc.perform(request).andExpect(status().isUnauthorized());
        }
        for (Role role : List.of(Role.USER, Role.EXTERNAL)) {
            for (MockHttpServletRequestBuilder request : adminRequests()) {
                mockMvc.perform(request.with(as(role, null))).andExpect(status().isForbidden());
            }
        }
        verifyNoInteractions(adminService);
        for (MockHttpServletRequestBuilder request : adminRequests()) {
            mockMvc.perform(request.with(as(Role.ADMIN, AdminRole.VOID))).andExpect(status().is2xxSuccessful());
        }
        AuthenticatedUser voidUser = user(Role.ADMIN, AdminRole.VOID);
        verify(adminService).getReportedComments(voidUser, 1, 20);
        verify(adminService).hide(voidUser, 10L);
        verify(adminService).unhide(voidUser, 10L);
        verify(adminService).delete(voidUser, 10L);
    }

    @Test
    void 잘못된_댓글과_신고_본문은_400이다() throws Exception {
        for (String body : List.of("{}", "{\"content\":\"  \"}", "{\"content\":\"" + "가".repeat(501) + "\"}")) {
            mockMvc.perform(json(post("/api/retrospective/15/comments"), body).with(as(Role.USER, null)))
                    .andExpect(status().isBadRequest());
        }
        for (String body : List.of("{}", "{\"reason\":\"NOPE\"}", "{\"reason\":\"SPAM\",\"detail\":\"" + "가".repeat(201) + "\"}")) {
            mockMvc.perform(json(post("/api/retrospective/15/comments/10/report"), body).with(as(Role.USER, null)))
                    .andExpect(status().isBadRequest());
        }
        verifyNoInteractions(commentService);
    }

    private static List<MockHttpServletRequestBuilder> userRequests() {
        return List.of(
                post("/api/retrospective/15/like"),
                get("/api/retrospective/15/comments"),
                json(post("/api/retrospective/15/comments"), "{\"content\":\"댓글\"}"),
                delete("/api/retrospective/15/comments/10"),
                post("/api/retrospective/15/comments/10/like"),
                json(post("/api/retrospective/15/comments/10/report"), "{\"reason\":\"SPAM\"}"),
                get("/api/retrospective/15/likes"),
                get("/api/retrospective/15/comments/10/likes"));
    }

    private static List<MockHttpServletRequestBuilder> adminRequests() {
        return List.of(
                get("/api/admin/retrospective-comments/reported"),
                patch("/api/admin/retrospective-comments/10/hide"),
                patch("/api/admin/retrospective-comments/10/unhide"),
                delete("/api/admin/retrospective-comments/10"));
    }

    private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, String body) {
        return request.contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private static RequestPostProcessor as(Role role, AdminRole adminRole) {
        return authentication(new UsernamePasswordAuthenticationToken(user(role, adminRole), null,
                List.of(new SimpleGrantedAuthority("ROLE_" + role.name()))));
    }

    private static AuthenticatedUser user(Role role, AdminRole adminRole) {
        return new AuthenticatedUser(1L, "user@gsm.hs.kr", "사용자", null, role, adminRole, null, false, null);
    }
}
