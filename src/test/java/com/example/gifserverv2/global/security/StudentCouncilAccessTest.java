package com.example.gifserverv2.global.security;

import com.example.gifserverv2.domain.ai.service.AiSummaryService;
import com.example.gifserverv2.domain.form.controller.FormController;
import com.example.gifserverv2.domain.form.service.AdminFormService;
import com.example.gifserverv2.domain.form.service.ClientFormService;
import com.example.gifserverv2.domain.form.service.FormFileService;
import com.example.gifserverv2.domain.notice.controller.NoticeController;
import com.example.gifserverv2.domain.notice.service.NoticeService;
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

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest({FormController.class, NoticeController.class})
@Import({SecurityConfig.class, TokenAuthenticationFilter.class})
class StudentCouncilAccessTest {

    @Autowired MockMvc mockMvc;

    @MockitoBean JwtTokenProvider jwtTokenProvider;
    @MockitoBean JpaMetamodelMappingContext jpaMetamodelMappingContext;
    @MockitoBean AdminFormService adminFormService;
    @MockitoBean ClientFormService clientFormService;
    @MockitoBean FormFileService formFileService;
    @MockitoBean AiSummaryService aiSummaryService;
    @MockitoBean NoticeService noticeService;

    @Test
    void 학생회는_제출_목록과_마감_준수_수정과_공지_작성을_할_수_있다() throws Exception {
        RequestPostProcessor council = as(Role.USER, true);
        mockMvc.perform(submitList().with(council)).andExpect(status().isOk());
        mockMvc.perform(deadlineCompliance().with(council)).andExpect(status().isNoContent());
        mockMvc.perform(createNotice().with(council)).andExpect(status().isOk());
        mockMvc.perform(get("/api/notice/teachers").with(council)).andExpect(status().isOk());
    }

    @Test
    void 일반_학생은_학생회_권한_API에서_403이다() throws Exception {
        RequestPostProcessor student = as(Role.USER, false);
        mockMvc.perform(submitList().with(student)).andExpect(status().isForbidden());
        mockMvc.perform(deadlineCompliance().with(student)).andExpect(status().isForbidden());
        mockMvc.perform(createNotice().with(student)).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/notice/teachers").with(student)).andExpect(status().isForbidden());
    }

    @Test
    void 선생님은_기존처럼_호출할_수_있다() throws Exception {
        RequestPostProcessor teacher = as(Role.ADMIN, false);
        mockMvc.perform(submitList().with(teacher)).andExpect(status().isOk());
        mockMvc.perform(deadlineCompliance().with(teacher)).andExpect(status().isNoContent());
        mockMvc.perform(createNotice().with(teacher)).andExpect(status().isOk());
        mockMvc.perform(get("/api/notice/teachers").with(teacher)).andExpect(status().isOk());
    }

    @Test
    void 학생회_표시가_있어도_외부_사용자는_403이다() throws Exception {
        RequestPostProcessor external = as(Role.EXTERNAL, true);
        mockMvc.perform(submitList().with(external)).andExpect(status().isForbidden());
        mockMvc.perform(createNotice().with(external)).andExpect(status().isForbidden());
    }

    @Test
    void 학생회도_공지_삭제와_양식_관리는_할_수_없다() throws Exception {
        RequestPostProcessor council = as(Role.USER, true);
        mockMvc.perform(delete("/api/notice/1").with(council)).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/form/admin").with(council)).andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/form/1").with(council)).andExpect(status().isForbidden());
    }

    private MockHttpServletRequestBuilder submitList() {
        return get("/api/form/admin/submit").param("formId", "1");
    }

    private MockHttpServletRequestBuilder deadlineCompliance() {
        return patch("/api/form/admin/submit/1/deadline-compliance")
                .contentType(MediaType.APPLICATION_JSON).content("{\"deadlineComplied\":true}");
    }

    private MockHttpServletRequestBuilder createNotice() {
        return post("/api/notice")
                .contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"제목\",\"content\":\"내용\"}");
    }

    private RequestPostProcessor as(Role role, boolean studentCouncil) {
        AuthenticatedUser principal = new AuthenticatedUser(
                1L, "user@test.com", "사용자", null, role, null, null, false, null, studentCouncil);
        return authentication(new UsernamePasswordAuthenticationToken(
                principal, null, List.of(new SimpleGrantedAuthority("ROLE_" + role.name()))));
    }
}
