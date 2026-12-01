package com.example.gifserverv2.domain.project.service;

import com.example.gifserverv2.domain.project.dto.request.UpdateProjectRequest;
import com.example.gifserverv2.domain.project.entity.Project;
import com.example.gifserverv2.domain.project.entity.ProjectMember;
import com.example.gifserverv2.domain.project.repository.ProjectMemberRepository;
import com.example.gifserverv2.domain.project.repository.ProjectRepository;
import com.example.gifserverv2.domain.push.service.PushSenderService;
import com.example.gifserverv2.domain.user.entity.ClientRole;
import com.example.gifserverv2.domain.user.entity.Role;
import com.example.gifserverv2.domain.user.entity.UserEntity;
import com.example.gifserverv2.domain.user.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.MutablePropertyValues;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.format.support.DefaultFormattingConversionService;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.DataBinder;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DataJpaTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect"
})
@Import({CommandProjectService.class, ProjectWriterService.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class ProjectEditPermissionTest {

    @Autowired CommandProjectService commandProjectService;
    @Autowired ProjectRepository projectRepository;
    @Autowired ProjectMemberRepository projectMemberRepository;
    @Autowired UserRepository userRepository;
    @MockitoBean QueryProjectService queryProjectService;
    @MockitoBean ProjectLogoStorageService projectLogoStorageService;
    @MockitoBean PushSenderService pushSenderService;

    private final MultipartFile logo = new MockMultipartFile("logo", "logo.png", "image/png", new byte[]{1});
    private Long projectId;
    private Long leader;
    private Long member;
    private Long otherLeader;
    private Long loner;

    @BeforeEach
    void setUp() {
        Project project = projectRepository.save(Project.builder().name("지프").teamName("보이드").description("설명")
                .logo("old.png").grade(1).aiSummary("요약").build());
        Project other = projectRepository.save(Project.builder().name("다른").teamName("다른팀").build());
        projectId = project.getId();
        leader = saveUser("leader");
        member = saveUser("member");
        otherLeader = saveUser("other");
        loner = saveUser("loner");
        addMember(project, leader, ClientRole.LEADER);
        addMember(project, member, ClientRole.MEMBER);
        addMember(other, otherLeader, ClientRole.LEADER);
        when(projectLogoStorageService.save(any())).thenReturn("new.png");
    }

    @AfterEach
    void tearDown() {
        projectMemberRepository.deleteAll();
        projectRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    void 팀원도_이름_설명_로고를_수정할_수_있다() {
        update(member, Map.of("name", "새이름", "description", "새설명"), logo);

        Project saved = project();
        assertThat(saved.getName()).isEqualTo("새이름");
        assertThat(saved.getDescription()).isEqualTo("새설명");
        assertThat(saved.getLogo()).isEqualTo("new.png");
        assertThat(saved.getAiSummary()).isNull();
        verify(projectLogoStorageService).delete("old.png");
    }

    @Test
    void 팀원도_로고를_업로드할_수_있다() {
        commandProjectService.uploadLogo(projectId, member, logo);

        assertThat(project().getLogo()).isEqualTo("new.png");
        verify(projectLogoStorageService).delete("old.png");
    }

    @Test
    void 팀장과_팀원_모두_팀명을_보내도_바뀌지_않는다() {
        update(leader, Map.of("teamName", "바꾼팀"), null);
        update(member, Map.of("teamName", "바꾼팀"), null);

        assertThat(project().getTeamName()).isEqualTo("보이드");
        assertThat(project().getAiSummary()).isEqualTo("요약");
    }

    @Test
    void 팀원이_팀원을_추가하거나_제외하면_403이고_함께_보낸_값도_바뀌지_않는다() {
        assertForbidden(() -> update(member, Map.of("name", "새이름", "addMemberIds", loner), logo));
        assertForbidden(() -> update(member, Map.of("name", "새이름", "removeMemberIds", member), logo));

        assertNothingChanged();
        assertThat(projectMemberRepository.existsByUserId(loner)).isFalse();
        assertThat(projectMemberRepository.existsByProjectIdAndUserId(projectId, member)).isTrue();
    }

    @Test
    void 팀원이_빈_팀원_목록과_기존_학년을_함께_보내도_수정된다() {
        update(member, Map.of("name", "새이름", "addMemberIds", "", "removeMemberIds", "", "grade", "1"), null);

        assertThat(project().getName()).isEqualTo("새이름");
    }

    @Test
    void 팀원이_학년을_바꾸면_403이다() {
        assertForbidden(() -> update(member, Map.of("name", "새이름", "grade", "2"), logo));

        assertNothingChanged();
    }

    @Test
    void 팀장은_팀원_추가_제외와_학년_변경을_할_수_있다() {
        update(leader, Map.of("addMemberIds", loner, "removeMemberIds", member, "grade", "2"), null);

        assertThat(projectMemberRepository.existsByProjectIdAndUserId(projectId, loner)).isTrue();
        assertThat(projectMemberRepository.existsByProjectIdAndUserId(projectId, member)).isFalse();
        assertThat(project().getGrade()).isEqualTo(2);
    }

    @Test
    void 팀원이_아니면_다른_팀_팀장이어도_403이다() {
        for (Long outsider : new Long[]{otherLeader, loner}) {
            assertForbidden(() -> update(outsider, Map.of("name", "새이름"), logo));
            assertForbidden(() -> commandProjectService.uploadLogo(projectId, outsider, logo));
        }

        assertNothingChanged();
    }

    private void update(Long userId, Map<String, ?> values, MultipartFile file) {
        UpdateProjectRequest request = new UpdateProjectRequest();
        DataBinder binder = new DataBinder(request);
        binder.setConversionService(new DefaultFormattingConversionService());
        binder.bind(new MutablePropertyValues(values));
        assertThat(binder.getBindingResult().hasErrors()).isFalse();
        commandProjectService.updateProject(projectId, userId, request, file);
    }

    private void assertForbidden(Runnable action) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(ResponseStatusException.class,
                e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN));
    }

    private void assertNothingChanged() {
        Project saved = project();
        assertThat(saved.getName()).isEqualTo("지프");
        assertThat(saved.getGrade()).isEqualTo(1);
        assertThat(saved.getLogo()).isEqualTo("old.png");
        assertThat(saved.getAiSummary()).isEqualTo("요약");
        verifyNoInteractions(projectLogoStorageService, pushSenderService);
    }

    private Project project() {
        return projectRepository.findById(projectId).orElseThrow();
    }

    private Long saveUser(String id) {
        return userRepository.save(new UserEntity(id + "@gsm.hs.kr", id, null, Role.USER)).getId();
    }

    private void addMember(Project project, Long userId, ClientRole role) {
        projectMemberRepository.save(ProjectMember.builder().project(project).userId(userId).role(role).build());
    }
}
