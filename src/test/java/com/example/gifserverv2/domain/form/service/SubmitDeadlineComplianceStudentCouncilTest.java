package com.example.gifserverv2.domain.form.service;

import com.example.gifserverv2.domain.form.entity.Form;
import com.example.gifserverv2.domain.form.entity.FormSubmit;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect"
})
@Import({AdminFormService.class, QueryFormService.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class SubmitDeadlineComplianceStudentCouncilTest {

    private static final long COUNCIL_ID = 100L;
    private static final long OTHER_STUDENT_ID = 200L;
    private static final long TEACHER_ID = 300L;

    @Autowired AdminFormService adminFormService;
    @Autowired FormRepository formRepository;
    @Autowired FormSubmitRepository formSubmitRepository;
    @Autowired ProjectRepository projectRepository;
    @Autowired ProjectMemberRepository projectMemberRepository;
    @MockitoBean PushSenderService pushSenderService;
    @MockitoBean FileStorageService fileStorageService;

    private Long ownSubmitId;
    private Long otherSubmitId;

    @BeforeEach
    void setUp() {
        formSubmitRepository.deleteAll();
        formRepository.deleteAll();
        projectMemberRepository.deleteAll();
        projectRepository.deleteAll();

        Form form = formRepository.save(Form.builder()
                .title("기획서 제출")
                .deadline(LocalDateTime.now().plusDays(3))
                .announced(true)
                .fields(new ArrayList<>())
                .build());
        Project own = saveProject("학생회팀", COUNCIL_ID, ClientRole.MEMBER);
        Project other = saveProject("다른팀", OTHER_STUDENT_ID, ClientRole.LEADER);
        ownSubmitId = saveSubmit(form, own.getId(), COUNCIL_ID);
        otherSubmitId = saveSubmit(form, other.getId(), OTHER_STUDENT_ID);
    }

    @Test
    void 학생회는_다른_팀_제출의_마감_준수_여부를_바꿀_수_있고_커밋된다() {
        adminFormService.updateSubmitDeadlineCompliance(studentCouncil(), otherSubmitId, false);

        assertThat(override(otherSubmitId)).isFalse();
    }

    @Test
    void 학생회가_자기_팀_제출을_바꾸면_403이고_바뀌지_않는다() {
        assertThatThrownBy(() -> adminFormService.updateSubmitDeadlineCompliance(studentCouncil(), ownSubmitId, false))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> {
                    ResponseStatusException ex = (ResponseStatusException) e;
                    assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(ex.getReason()).isEqualTo("자기 팀 제출의 마감 준수 여부는 변경할 수 없습니다.");
                });

        assertThat(override(ownSubmitId)).isNull();
    }

    @Test
    void 없는_제출은_자기_팀_검사보다_먼저_404다() {
        assertThatThrownBy(() -> adminFormService.updateSubmitDeadlineCompliance(studentCouncil(), 999_999L, false))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> {
                    ResponseStatusException ex = (ResponseStatusException) e;
                    assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
                    assertThat(ex.getReason()).isEqualTo("제출한 양식이 없습니다.");
                });
    }

    @Test
    void 선생님은_팀원_검사_없이_어느_제출이든_바꿀_수_있다() {
        projectMemberRepository.save(ProjectMember.builder()
                .project(projectRepository.findById(formSubmitRepository.findById(ownSubmitId).orElseThrow().getProjectId()).orElseThrow())
                .userId(TEACHER_ID).role(ClientRole.MEMBER).build());

        adminFormService.updateSubmitDeadlineCompliance(teacher(), ownSubmitId, false);
        adminFormService.updateSubmitDeadlineCompliance(teacher(), otherSubmitId, false);

        assertThat(override(ownSubmitId)).isFalse();
        assertThat(override(otherSubmitId)).isFalse();

        adminFormService.updateSubmitDeadlineCompliance(teacher(), ownSubmitId, null);

        assertThat(override(ownSubmitId)).isNull();
    }

    private Boolean override(Long submitId) {
        return formSubmitRepository.findById(submitId).orElseThrow().getDeadlineCompliedOverride();
    }

    private Project saveProject(String teamName, Long memberId, ClientRole role) {
        Project project = projectRepository.save(Project.builder().name(teamName + " 프로젝트").teamName(teamName).build());
        projectMemberRepository.save(ProjectMember.builder().project(project).userId(memberId).role(role).build());
        return project;
    }

    private Long saveSubmit(Form form, Long projectId, Long userId) {
        return formSubmitRepository.save(FormSubmit.builder()
                .form(form)
                .projectId(projectId)
                .submittedByUserId(userId)
                .build()).getId();
    }

    private static AuthenticatedUser studentCouncil() {
        return new AuthenticatedUser(COUNCIL_ID, "council@gsm.hs.kr", "학생회", "2101", Role.USER,
                null, null, false, ClientRole.MEMBER, true);
    }

    private static AuthenticatedUser teacher() {
        return new AuthenticatedUser(TEACHER_ID, "teacher@gsm.hs.kr", "선생님", null, Role.ADMIN,
                AdminRole.GENERAL_TEACHER, null, false, null);
    }
}
