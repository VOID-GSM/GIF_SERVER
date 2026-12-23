package com.example.gifserverv2.domain.project.service;

import com.example.gifserverv2.domain.project.dto.request.CreateProjectRequest;
import com.example.gifserverv2.domain.project.dto.request.UpdateProjectRequest;
import com.example.gifserverv2.domain.project.entity.Project;
import com.example.gifserverv2.domain.project.entity.ProjectMember;
import com.example.gifserverv2.domain.project.repository.ProjectMemberRepository;
import com.example.gifserverv2.domain.project.repository.ProjectRepository;
import com.example.gifserverv2.domain.push.service.PushSenderService;
import com.example.gifserverv2.domain.user.entity.AdminRole;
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
import org.springframework.format.support.DefaultFormattingConversionService;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.DataBinder;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DataJpaTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect"
})
@Import({CommandProjectService.class, ProjectWriterService.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class ProjectMembershipRuleTest {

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
    private Long otherTeamStudent;
    private Long freeStudent;
    private Long anotherFreeStudent;
    private Long teacher;
    private Long external;

    @BeforeEach
    void setUp() {
        Project project = projectRepository.save(Project.builder().name("지프").teamName("보이드").logo("old.png").build());
        Project other = projectRepository.save(Project.builder().name("다른").teamName("다른팀").build());
        projectId = project.getId();
        leader = saveUser("leader", Role.USER);
        otherTeamStudent = saveUser("other", Role.USER);
        freeStudent = saveUser("free", Role.USER);
        anotherFreeStudent = saveUser("free2", Role.USER);
        teacher = saveTeacher("teacher");
        external = saveUser("external", Role.EXTERNAL);
        addMember(project, leader, ClientRole.LEADER);
        addMember(other, otherTeamStudent, ClientRole.LEADER);
        when(projectLogoStorageService.save(any())).thenReturn("new.png");
    }

    @AfterEach
    void tearDown() {
        projectMemberRepository.deleteAll();
        projectRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    void 이미_팀이_있는_학생이_프로젝트를_만들면_409이고_아무것도_생기지_않는다() {
        assertStatus(HttpStatus.CONFLICT, () -> create(leader, List.of(freeStudent), logo));

        assertThat(projectRepository.count()).isEqualTo(2);
        assertThat(projectMemberRepository.existsByUserId(freeStudent)).isFalse();
        verify(projectLogoStorageService, never()).save(any());
    }

    @Test
    void 선생님이나_외부_사용자는_프로젝트를_만들_수_없다() {
        assertStatus(HttpStatus.FORBIDDEN, () -> create(teacher, List.of(), null));
        assertStatus(HttpStatus.FORBIDDEN, () -> create(external, List.of(), null));

        assertThat(projectRepository.count()).isEqualTo(2);
    }

    @Test
    void 만들_때_다른_팀_학생을_넣으면_409이다() {
        assertStatus(HttpStatus.CONFLICT, () -> create(freeStudent, List.of(otherTeamStudent), logo));

        assertThat(projectMemberRepository.existsByUserId(freeStudent)).isFalse();
        verify(projectLogoStorageService, never()).save(any());
    }

    @Test
    void 만들_때_선생님이나_외부_사용자를_팀원으로_넣으면_400이다() {
        assertStatus(HttpStatus.BAD_REQUEST, () -> create(freeStudent, List.of(teacher), null));
        assertStatus(HttpStatus.BAD_REQUEST, () -> create(freeStudent, List.of(external), null));

        assertThat(projectMemberRepository.existsByUserId(freeStudent)).isFalse();
    }

    @Test
    void 만들_때_없는_사용자를_넣으면_404이다() {
        assertStatus(HttpStatus.NOT_FOUND, () -> create(freeStudent, List.of(-1L), null));
    }

    @Test
    void 만들_때_같은_팀원을_두_번_보내도_한_번만_들어간다() {
        Long created = commandProjectService.createProject(freeStudent,
                request(List.of(anotherFreeStudent, anotherFreeStudent), logo));

        assertThat(projectMemberRepository.findAllByProjectId(created)).hasSize(2);
        assertThat(projectRepository.findById(created).orElseThrow().getLogo()).isEqualTo("new.png");
    }

    @Test
    void 로고가_잘못되면_400이고_프로젝트가_생기지_않는다() {
        when(projectLogoStorageService.save(any())).thenThrow(new IllegalArgumentException("형식 오류"));

        assertThatThrownBy(() -> create(freeStudent, List.of(), logo)).isInstanceOf(IllegalArgumentException.class);

        assertThat(projectRepository.count()).isEqualTo(2);
        assertThat(projectMemberRepository.existsByUserId(freeStudent)).isFalse();
    }

    @Test
    void 로고를_저장한_뒤_프로젝트_저장이_실패하면_저장한_로고를_지운다() {
        CreateProjectRequest tooLongName = new CreateProjectRequest("가".repeat(30), "팀", null, null, List.of(), logo);

        assertThatThrownBy(() -> commandProjectService.createProject(freeStudent, tooLongName))
                .isNotInstanceOf(ResponseStatusException.class);

        verify(projectLogoStorageService).delete("new.png");
        assertThat(projectMemberRepository.existsByUserId(freeStudent)).isFalse();
    }

    @Test
    void 팀장이_다른_팀_학생을_추가하면_409이고_함께_보낸_이름과_로고도_바뀌지_않는다() {
        assertStatus(HttpStatus.CONFLICT,
                () -> update(leader, Map.of("name", "새이름", "addMemberIds", otherTeamStudent), logo));

        assertUnchanged();
        verify(projectLogoStorageService, never()).save(any());
        verify(projectLogoStorageService, never()).delete(anyString());
    }

    @Test
    void 팀장이_선생님이나_외부_사용자를_추가하면_400이다() {
        assertStatus(HttpStatus.BAD_REQUEST, () -> update(leader, Map.of("addMemberIds", teacher), null));
        assertStatus(HttpStatus.BAD_REQUEST, () -> update(leader, Map.of("addMemberIds", external), null));

        assertThat(projectMemberRepository.existsByUserId(teacher)).isFalse();
        assertThat(projectMemberRepository.existsByUserId(external)).isFalse();
    }

    @Test
    void 팀장이_없는_사용자를_추가하면_404이다() {
        assertStatus(HttpStatus.NOT_FOUND, () -> update(leader, Map.of("addMemberIds", "-1"), null));
    }

    @Test
    void 팀장이_소속_없는_학생을_추가하면_들어간다() {
        update(leader, Map.of("addMemberIds", freeStudent), null);

        assertThat(projectMemberRepository.existsByProjectIdAndUserId(projectId, freeStudent)).isTrue();
    }

    @Test
    void 수정에서_로고가_잘못되면_이름도_바뀌지_않고_이전_로고를_지우지_않는다() {
        when(projectLogoStorageService.save(any())).thenThrow(new IllegalArgumentException("형식 오류"));

        assertThatThrownBy(() -> update(leader, Map.of("name", "새이름", "addMemberIds", freeStudent), logo))
                .isInstanceOf(IllegalArgumentException.class);

        assertUnchanged();
        assertThat(projectMemberRepository.existsByUserId(freeStudent)).isFalse();
        verify(projectLogoStorageService, never()).delete(anyString());
    }

    @Test
    void 수정에_성공하면_커밋_뒤_이전_로고를_지운다() {
        update(leader, Map.of("name", "새이름"), logo);

        Project saved = projectRepository.findById(projectId).orElseThrow();
        assertThat(saved.getName()).isEqualTo("새이름");
        assertThat(saved.getLogo()).isEqualTo("new.png");
        verify(projectLogoStorageService).delete("old.png");
        verify(projectLogoStorageService, never()).delete("new.png");
    }

    private void create(Long userId, List<Long> memberIds, MultipartFile file) {
        commandProjectService.createProject(userId, request(memberIds, file));
    }

    private static CreateProjectRequest request(List<Long> memberIds, MultipartFile file) {
        return new CreateProjectRequest("새프로젝트", "새팀", null, 1, memberIds, file);
    }

    private void update(Long userId, Map<String, ?> values, MultipartFile file) {
        UpdateProjectRequest request = new UpdateProjectRequest();
        DataBinder binder = new DataBinder(request);
        binder.setConversionService(new DefaultFormattingConversionService());
        binder.bind(new MutablePropertyValues(values));
        assertThat(binder.getBindingResult().hasErrors()).isFalse();
        commandProjectService.updateProject(projectId, userId, request, file);
    }

    private void assertUnchanged() {
        Project saved = projectRepository.findById(projectId).orElseThrow();
        assertThat(saved.getName()).isEqualTo("지프");
        assertThat(saved.getLogo()).isEqualTo("old.png");
    }

    private static void assertStatus(HttpStatus status, Runnable action) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(ResponseStatusException.class,
                e -> assertThat(e.getStatusCode()).isEqualTo(status));
    }

    private Long saveUser(String id, Role role) {
        return userRepository.save(new UserEntity(id + "@gsm.hs.kr", id, null, role)).getId();
    }

    private Long saveTeacher(String id) {
        UserEntity user = new UserEntity(id + "@gsm.hs.kr", id, null, Role.ADMIN);
        user.updateAdminAdditionalInfo(AdminRole.GENERAL_TEACHER, id, null, false);
        return userRepository.save(user).getId();
    }

    private void addMember(Project project, Long userId, ClientRole role) {
        projectMemberRepository.save(ProjectMember.builder().project(project).userId(userId).role(role).build());
    }
}
