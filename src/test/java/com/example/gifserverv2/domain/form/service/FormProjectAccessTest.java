package com.example.gifserverv2.domain.form.service;

import com.example.gifserverv2.domain.form.dto.request.SubmitFormRequest;
import com.example.gifserverv2.domain.form.dto.response.ListFormResponse;
import com.example.gifserverv2.domain.form.entity.Form;
import com.example.gifserverv2.domain.form.repository.FormRepository;
import com.example.gifserverv2.domain.form.repository.FormSubmitRepository;
import com.example.gifserverv2.domain.project.entity.Project;
import com.example.gifserverv2.domain.project.entity.ProjectMember;
import com.example.gifserverv2.domain.project.repository.ProjectMemberRepository;
import com.example.gifserverv2.domain.project.repository.ProjectRepository;
import com.example.gifserverv2.domain.push.service.PushSenderService;
import com.example.gifserverv2.domain.user.entity.AdminRole;
import com.example.gifserverv2.domain.user.entity.ClientRole;
import com.example.gifserverv2.domain.user.entity.Role;
import com.example.gifserverv2.global.file.FileStorageService;
import com.example.gifserverv2.global.security.AuthenticatedUser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect"
})
@Import({ClientFormService.class, QueryFormService.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class FormProjectAccessTest {

    private static final long MEMBER_ID = 100L;
    private static final long OTHER_TEAM_ID = 200L;
    private static final long TEACHER_ID = 300L;

    @Autowired ClientFormService clientFormService;
    @Autowired FormRepository formRepository;
    @Autowired FormSubmitRepository formSubmitRepository;
    @Autowired ProjectRepository projectRepository;
    @Autowired ProjectMemberRepository projectMemberRepository;
    @MockitoBean PushSenderService pushSenderService;
    @MockitoBean FileStorageService fileStorageService;

    private Long projectId;
    private Form form;

    @BeforeEach
    void setUp() {
        formSubmitRepository.deleteAll();
        formRepository.deleteAll();
        projectMemberRepository.deleteAll();
        projectRepository.deleteAll();

        Project project = projectRepository.save(Project.builder().name("지프").teamName("헬로로").build());
        projectId = project.getId();
        projectMemberRepository.save(ProjectMember.builder().project(project).userId(MEMBER_ID)
                .role(ClientRole.LEADER).build());
        Project otherProject = projectRepository.save(Project.builder().name("다른 팀").teamName("다른팀").build());
        projectMemberRepository.save(ProjectMember.builder().project(otherProject).userId(OTHER_TEAM_ID)
                .role(ClientRole.LEADER).build());

        form = formRepository.save(Form.builder()
                .title("기획서 제출")
                .deadline(LocalDateTime.now().plusDays(3))
                .announced(true)
                .fields(new ArrayList<>())
                .build());
    }

    @Test
    void 다른_팀_학생이_제출_내역을_조회하면_403이다() {
        submit();

        assertForbidden(() -> clientFormService.getMySubmit(student(OTHER_TEAM_ID), form.getId(), projectId));
    }

    @Test
    void 다른_팀_학생은_제출하지_않은_양식도_404가_아니라_403이다() {
        assertForbidden(() -> clientFormService.getMySubmit(student(OTHER_TEAM_ID), form.getId(), projectId));
    }

    @Test
    void 팀원과_선생님은_제출_내역을_조회한다() {
        Long submitId = submit();

        assertThat(clientFormService.getMySubmit(student(MEMBER_ID), form.getId(), projectId).submitId())
                .isEqualTo(submitId);
        assertThat(clientFormService.getMySubmit(teacher(), form.getId(), projectId).submitId())
                .isEqualTo(submitId);
    }

    @Test
    void 다른_팀_학생이_projectId로_양식_목록을_조회하면_403이다() {
        assertForbidden(() -> clientFormService.getAnnouncedForms(student(OTHER_TEAM_ID), projectId));
    }

    @Test
    void projectId_없이_양식_목록을_조회하면_누구나_조회한다() {
        assertThat(clientFormService.getAnnouncedForms(student(OTHER_TEAM_ID), null))
                .extracting(ListFormResponse::submitted)
                .containsExactly(false);
    }

    @Test
    void 선생님은_어느_팀의_제출_여부든_조회한다() {
        submit();

        assertThat(clientFormService.getAnnouncedForms(teacher(), projectId))
                .extracting(ListFormResponse::submitted)
                .containsExactly(true);
    }

    @Test
    void 다른_팀_학생이_projectId로_양식_상세를_조회하면_403이다() {
        assertForbidden(() -> clientFormService.getForm(student(OTHER_TEAM_ID), form.getId(), projectId));
    }

    @Test
    void 선생님은_projectId로_어느_팀의_양식_상세든_조회한다() {
        assertThat(clientFormService.getForm(teacher(), form.getId(), projectId)).isNotNull();
    }

    @Test
    void projectId_없이_양식_상세를_조회하면_누구나_조회한다() {
        assertThat(clientFormService.getForm(student(OTHER_TEAM_ID), form.getId(), null)).isNotNull();
    }

    private Long submit() {
        return clientFormService.submitForm(MEMBER_ID, new SubmitFormRequest(form.getId(), projectId, List.of()));
    }

    private void assertForbidden(Runnable action) {
        assertThatThrownBy(action::run)
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(((ResponseStatusException) e).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN));
    }

    private static AuthenticatedUser student(long userId) {
        return new AuthenticatedUser(userId, userId + "@gsm.hs.kr", "학생", "2101", Role.USER, null, null, false, ClientRole.LEADER);
    }

    private static AuthenticatedUser teacher() {
        return new AuthenticatedUser(TEACHER_ID, "teacher@gsm.hs.kr", "선생님", null, Role.ADMIN, AdminRole.GENERAL_TEACHER, null, false, null);
    }
}
