package com.example.gifserverv2.global.security;

import com.example.gifserverv2.domain.award.controller.AwardSettingController;
import com.example.gifserverv2.domain.award.controller.AwardVoteController;
import com.example.gifserverv2.domain.award.service.AwardResultService;
import com.example.gifserverv2.domain.award.service.AwardSettingService;
import com.example.gifserverv2.domain.award.service.AwardTieDecisionService;
import com.example.gifserverv2.domain.award.service.AwardVoteService;
import com.example.gifserverv2.domain.score.controller.ScoreNoticeController;
import com.example.gifserverv2.domain.score.service.ScoreNoticeService;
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
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest({AwardVoteController.class, AwardSettingController.class, ScoreNoticeController.class})
@Import({SecurityConfig.class, TokenAuthenticationFilter.class})
class AwardAccessTest {

    private static final String VOTE_BODY = """
            {"type":"POPULAR","grade":1,"projectId":10}""";

    @Autowired MockMvc mockMvc;
    @MockitoBean JwtTokenProvider jwtTokenProvider;
    @MockitoBean JpaMetamodelMappingContext jpaMetamodelMappingContext;
    @MockitoBean AwardVoteService awardVoteService;
    @MockitoBean AwardSettingService awardSettingService;
    @MockitoBean AwardResultService awardResultService;
    @MockitoBean AwardTieDecisionService awardTieDecisionService;
    @MockitoBean ScoreNoticeService scoreNoticeService;

    @Test
    void 로그인한_모든_사용자는_후보_내투표_투표저장을_호출할_수_있다() throws Exception {
        for (RequestPostProcessor caller : List.of(
                as(Role.USER, null), as(Role.ADMIN, AdminRole.GENERAL_TEACHER),
                as(Role.ADMIN, AdminRole.VOID), as(Role.EXTERNAL, null))) {
            mockMvc.perform(get("/api/award/candidates").param("grade", "1").with(caller))
                    .andExpect(status().isOk());
            mockMvc.perform(get("/api/award/vote").with(caller))
                    .andExpect(status().isOk());
            mockMvc.perform(put("/api/award/vote").with(caller)
                            .contentType(MediaType.APPLICATION_JSON).content(VOTE_BODY))
                    .andExpect(status().isOk());
        }
    }

    @Test
    void 비로그인은_투표_경로에서_401이고_서비스를_부르지_않는다() throws Exception {
        mockMvc.perform(get("/api/award/candidates").param("grade", "1")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/award/vote")).andExpect(status().isUnauthorized());
        mockMvc.perform(put("/api/award/vote").contentType(MediaType.APPLICATION_JSON).content(VOTE_BODY))
                .andExpect(status().isUnauthorized());
        verify(awardVoteService, never()).getCandidates(any(), any());
        verify(awardVoteService, never()).getMyVote(any());
        verify(awardVoteService, never()).saveMyVote(any(), any());
    }

    @Test
    void 관리자는_설정과_결과를_호출할_수_있다() throws Exception {
        for (AdminRole adminRole : AdminRole.values()) {
            RequestPostProcessor admin = as(Role.ADMIN, adminRole);
            mockMvc.perform(get("/api/award/settings").with(admin)).andExpect(status().isOk());
            mockMvc.perform(patch("/api/award/settings").with(admin)
                    .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isOk());
            mockMvc.perform(get("/api/award/result").param("type", "POPULAR").param("grade", "1").with(admin))
                    .andExpect(status().isOk());
            mockMvc.perform(put("/api/award/result/winner").with(admin)
                    .contentType(MediaType.APPLICATION_JSON).content(VOTE_BODY)).andExpect(status().isOk());
            mockMvc.perform(delete("/api/award/result/winner").param("type", "POPULAR").param("grade", "1").with(admin))
                    .andExpect(status().isNoContent());
        }
    }

    @Test
    void 재학생은_설정과_결과에서_403_ACCESS_DENIED이고_서비스를_부르지_않는다() throws Exception {
        for (RequestBuilder request : adminOnlyRequests(as(Role.USER, null))) {
            mockMvc.perform(request)
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value(AccessDeniedCode.ACCESS_DENIED.name()));
        }
        verifyAdminOnlyServicesNotCalled();
    }

    @Test
    void 외부_사용자는_설정과_결과에서_403_EXTERNAL_USER_FORBIDDEN이고_서비스를_부르지_않는다() throws Exception {
        for (RequestBuilder request : adminOnlyRequests(as(Role.EXTERNAL, null))) {
            mockMvc.perform(request)
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value(AccessDeniedCode.EXTERNAL_USER_FORBIDDEN.name()));
        }
        verifyAdminOnlyServicesNotCalled();
    }

    @Test
    void 비로그인은_설정과_결과에서_401이다() throws Exception {
        mockMvc.perform(get("/api/award/settings")).andExpect(status().isUnauthorized());
        mockMvc.perform(patch("/api/award/settings").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/award/result").param("type", "POPULAR").param("grade", "1"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(put("/api/award/result/winner").contentType(MediaType.APPLICATION_JSON).content(VOTE_BODY))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(delete("/api/award/result/winner").param("type", "POPULAR").param("grade", "1"))
                .andExpect(status().isUnauthorized());
        verifyAdminOnlyServicesNotCalled();
    }

    @Test
    void 연_규칙의_다른_메서드와_다른_award_경로는_외부_사용자에게_열리지_않는다() throws Exception {
        RequestPostProcessor external = as(Role.EXTERNAL, null);
        for (RequestBuilder request : List.of(
                post("/api/award/vote").with(external).contentType(MediaType.APPLICATION_JSON).content(VOTE_BODY),
                delete("/api/award/vote").with(external),
                patch("/api/award/vote").with(external),
                post("/api/award/candidates").with(external),
                get("/api/award/vote/1").with(external),
                get("/api/award/unknown").with(external))) {
            mockMvc.perform(request)
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value(AccessDeniedCode.EXTERNAL_USER_FORBIDDEN.name()));
        }
    }

    @Test
    void 공개된_수상팀은_로그인한_모든_사용자가_호출할_수_있고_비로그인은_401이다() throws Exception {
        for (RequestPostProcessor caller : List.of(
                as(Role.USER, null), as(Role.ADMIN, AdminRole.GENERAL_TEACHER),
                as(Role.ADMIN, AdminRole.VOID), as(Role.ADMIN, null), as(Role.EXTERNAL, null))) {
            mockMvc.perform(get("/api/award/winner").with(caller)).andExpect(status().isOk());
        }
        verify(awardResultService, times(5)).getPublicWinners();

        mockMvc.perform(get("/api/award/winner")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/award/winner").with(as(Role.EXTERNAL, null)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(AccessDeniedCode.EXTERNAL_USER_FORBIDDEN.name()));
        verify(awardResultService, times(5)).getPublicWinners();
    }

    @Test
    void 성적_공지_조회는_외부_사용자에게_열지_않는다() throws Exception {
        mockMvc.perform(get("/api/score/notice").with(as(Role.USER, null))).andExpect(status().isOk());
        mockMvc.perform(get("/api/score/notice").with(as(Role.ADMIN, AdminRole.GENERAL_TEACHER)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/score/notice").with(as(Role.EXTERNAL, null)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(AccessDeniedCode.EXTERNAL_USER_FORBIDDEN.name()));
        mockMvc.perform(get("/api/score/notice")).andExpect(status().isUnauthorized());
    }

    private List<RequestBuilder> adminOnlyRequests(RequestPostProcessor caller) {
        return List.of(
                get("/api/award/settings").with(caller),
                patch("/api/award/settings").with(caller).contentType(MediaType.APPLICATION_JSON).content("{}"),
                get("/api/award/result").param("type", "POPULAR").param("grade", "1").with(caller),
                put("/api/award/result/winner").with(caller).contentType(MediaType.APPLICATION_JSON).content(VOTE_BODY),
                delete("/api/award/result/winner").param("type", "POPULAR").param("grade", "1").with(caller));
    }

    private void verifyAdminOnlyServicesNotCalled() {
        verify(awardSettingService, never()).getSettings(any());
        verify(awardSettingService, never()).patchSettings(any(), any());
        verify(awardResultService, never()).getResult(any(), any(), any());
        verify(awardTieDecisionService, never()).decideWinner(any(), any());
        verify(awardTieDecisionService, never()).cancelDecision(any(), any(), any());
    }

    private RequestPostProcessor as(Role role, AdminRole adminRole) {
        AuthenticatedUser principal = new AuthenticatedUser(1L, "user@test.com", "사용자", null, role, adminRole, null, false, null);
        return authentication(new UsernamePasswordAuthenticationToken(
                principal, null, List.of(new SimpleGrantedAuthority("ROLE_" + role.name()))));
    }
}
