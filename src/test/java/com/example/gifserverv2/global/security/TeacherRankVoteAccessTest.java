package com.example.gifserverv2.global.security;

import com.example.gifserverv2.domain.project.repository.ProjectRepository;
import com.example.gifserverv2.domain.score.controller.TeacherRankVoteController;
import com.example.gifserverv2.domain.score.repository.TeacherRankVoteJpaRepository;
import com.example.gifserverv2.domain.score.service.EvaluationPeriodService;
import com.example.gifserverv2.domain.score.service.ScoreSupport;
import com.example.gifserverv2.domain.score.service.TeacherRankVoteService;
import com.example.gifserverv2.domain.user.entity.AdminRole;
import com.example.gifserverv2.domain.user.entity.Role;
import com.example.gifserverv2.domain.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.mapping.JpaMetamodelMappingContext;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.ArrayList;
import java.util.List;

import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(TeacherRankVoteController.class)
@Import({SecurityConfig.class, TokenAuthenticationFilter.class, TeacherRankVoteService.class})
class TeacherRankVoteAccessTest {

    private static final String VOTERS = "/api/score/vote/voters";
    private static final String RESULT = "/api/score/vote/result";

    @Autowired MockMvc mockMvc;
    @MockitoBean JwtTokenProvider jwtTokenProvider;
    @MockitoBean JpaMetamodelMappingContext jpaMetamodelMappingContext;
    @MockitoBean TeacherRankVoteJpaRepository voteRepository;
    @MockitoBean ProjectRepository projectRepository;
    @MockitoBean EvaluationPeriodService periodService;
    @MockitoBean ScoreSupport support;
    @MockitoBean UserRepository userRepository;

    @Test
    void 투표_현황은_MASTER가_호출할_수_있다() throws Exception {
        mockMvc.perform(get(VOTERS).param("grade", "1").with(as(Role.ADMIN, AdminRole.MASTER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.grade").value(1))
                .andExpect(jsonPath("$.totalCount").value(0))
                .andExpect(jsonPath("$.teachers").isArray());
        verify(voteRepository, times(1)).findByGrade(1);
    }

    @Test
    void 투표_현황은_MASTER가_아닌_관리자면_403이고_조회하지_않는다() throws Exception {
        for (AdminRole adminRole : List.of(AdminRole.MAJOR_TEACHER, AdminRole.GENERAL_TEACHER, AdminRole.VOID)) {
            mockMvc.perform(get(VOTERS).param("grade", "1").with(as(Role.ADMIN, adminRole)))
                    .andExpect(status().isForbidden());
        }
        verify(voteRepository, never()).findByGrade(anyInt());
    }

    @Test
    void 투표_현황은_비로그인이면_401이고_조회하지_않는다() throws Exception {
        mockMvc.perform(get(VOTERS).param("grade", "1")).andExpect(status().isUnauthorized());
        verify(voteRepository, never()).findByGrade(anyInt());
    }

    @Test
    void 투표_현황은_외부_사용자면_403_EXTERNAL_USER_FORBIDDEN이고_조회하지_않는다() throws Exception {
        mockMvc.perform(get(VOTERS).param("grade", "1").with(as(Role.EXTERNAL, null)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(AccessDeniedCode.EXTERNAL_USER_FORBIDDEN.name()));
        verify(voteRepository, never()).findByGrade(anyInt());
    }

    @Test
    void 투표_현황은_재학생이면_403_ACCESS_DENIED이고_조회하지_않는다() throws Exception {
        mockMvc.perform(get(VOTERS).param("grade", "1").with(as(Role.USER, null)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(AccessDeniedCode.ACCESS_DENIED.name()));
        verify(voteRepository, never()).findByGrade(anyInt());
    }

    @Test
    void 투표_현황은_역할이_없는_관리자면_학년이_잘못돼도_403이고_조회하지_않는다() throws Exception {
        RequestPostProcessor noRoleAdmin = as(Role.ADMIN, null);
        mockMvc.perform(get(VOTERS).param("grade", "1").with(noRoleAdmin)).andExpect(status().isForbidden());
        mockMvc.perform(get(VOTERS).param("grade", "3").with(noRoleAdmin)).andExpect(status().isForbidden());
        verify(voteRepository, never()).findByGrade(anyInt());
    }

    @Test
    void 투표_현황은_학년이_없거나_숫자가_아니거나_1_2가_아니면_400이다() throws Exception {
        RequestPostProcessor teacher = as(Role.ADMIN, AdminRole.MASTER);
        mockMvc.perform(get(VOTERS).with(teacher)).andExpect(status().isBadRequest());
        mockMvc.perform(get(VOTERS).param("grade", "abc").with(teacher)).andExpect(status().isBadRequest());
        for (String grade : List.of("0", "3")) {
            mockMvc.perform(get(VOTERS).param("grade", grade).with(teacher)).andExpect(status().isBadRequest());
        }
        verify(voteRepository, never()).findByGrade(anyInt());
    }

    @Test
    void 비로그인은_학년이_없어도_400이_아니라_401이다() throws Exception {
        mockMvc.perform(get(VOTERS)).andExpect(status().isUnauthorized());
        mockMvc.perform(get(VOTERS).with(as(Role.EXTERNAL, null))).andExpect(status().isForbidden());
    }

    @Test
    void 투표_결과는_MASTER가_호출할_수_있다() throws Exception {
        mockMvc.perform(get(RESULT).param("grade", "1").with(as(Role.ADMIN, AdminRole.MASTER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray());
        verify(projectRepository, times(1)).findByGrade(1);
    }

    @Test
    void 투표_결과는_MASTER가_아닌_관리자면_403이고_조회하지_않는다() throws Exception {
        List<AdminRole> adminRoles = new ArrayList<>(List.of(AdminRole.MAJOR_TEACHER, AdminRole.GENERAL_TEACHER, AdminRole.VOID));
        adminRoles.add(null);
        for (AdminRole adminRole : adminRoles) {
            mockMvc.perform(get(RESULT).param("grade", "1").with(as(Role.ADMIN, adminRole)))
                    .andExpect(status().isForbidden());
        }
        verify(projectRepository, never()).findByGrade(anyInt());
    }

    private RequestPostProcessor as(Role role, AdminRole adminRole) {
        AuthenticatedUser principal = new AuthenticatedUser(1L, "user@test.com", "사용자", null, role, adminRole, null, false, null);
        return authentication(new UsernamePasswordAuthenticationToken(
                principal, null, List.of(new SimpleGrantedAuthority("ROLE_" + role.name()))));
    }
}
