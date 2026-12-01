package com.example.gifserverv2.domain.project.service;

import com.example.gifserverv2.domain.project.dto.request.AssignProjectTeacherRequest;
import com.example.gifserverv2.domain.project.dto.request.RespondAssignmentRequest;
import com.example.gifserverv2.domain.project.entity.Project;
import com.example.gifserverv2.domain.project.entity.ProjectMember;
import com.example.gifserverv2.domain.project.entity.ProjectTeacherAssignment;
import com.example.gifserverv2.domain.project.entity.ProjectTeacherAssignment.AssignmentStatus;
import com.example.gifserverv2.domain.project.repository.ProjectMemberRepository;
import com.example.gifserverv2.domain.project.repository.ProjectRepository;
import com.example.gifserverv2.domain.project.repository.ProjectTeacherAssignmentRepository;
import com.example.gifserverv2.domain.push.listener.PushNotificationEventListener;
import com.example.gifserverv2.domain.push.service.PushSenderService;
import com.example.gifserverv2.domain.user.entity.AdminRole;
import com.example.gifserverv2.domain.user.entity.ClientRole;
import com.example.gifserverv2.domain.user.entity.Role;
import com.example.gifserverv2.domain.user.entity.UserEntity;
import com.example.gifserverv2.domain.user.repository.UserRepository;
import com.example.gifserverv2.global.security.AuthenticatedUser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

@DataJpaTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect"
})
@Import({AdminTeacherManagementService.class, TeacherAssignmentService.class, TeacherAssignmentNotifier.class,
        PushNotificationEventListener.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class TeacherAssignmentPushTest {

    @Autowired AdminTeacherManagementService adminService;
    @Autowired TeacherAssignmentService assignmentService;
    @Autowired ProjectTeacherAssignmentRepository assignmentRepository;
    @Autowired ProjectRepository projectRepository;
    @Autowired ProjectMemberRepository projectMemberRepository;
    @Autowired UserRepository userRepository;
    @Autowired PlatformTransactionManager transactionManager;
    @MockitoBean PushSenderService pushSenderService;

    private UserEntity master;
    private UserEntity otherMaster;
    private UserEntity teacher;
    private List<Long> studentIds;
    private Project project;

    @BeforeEach
    void setUp() {
        master = saveTeacher("master", "마스터", AdminRole.MASTER);
        otherMaster = saveTeacher("master2", "다른마스터", AdminRole.MASTER);
        teacher = saveTeacher("teacher", "김교사", AdminRole.MAJOR_TEACHER);
        project = projectRepository.save(Project.builder().name("지프").teamName("보이드").build());
        Project otherProject = projectRepository.save(Project.builder().name("다른").teamName("다른팀").build());
        studentIds = List.of(saveMember(project, "s1", ClientRole.LEADER), saveMember(project, "s2", ClientRole.MEMBER));
        saveMember(otherProject, "s3", ClientRole.LEADER);
    }

    @AfterEach
    void tearDown() {
        assignmentRepository.deleteAll();
        projectMemberRepository.deleteAll();
        projectRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    void 배정을_요청하면_요청받은_선생님에게만_알린다() {
        Long id = request();

        verifyPush(List.of(teacher.getId()), "담당 교사 배정 요청", "'지프' 프로젝트(보이드 팀)", "/",
                "teacher-assignment-requested-" + id);
        verifyNoMoreInteractions(pushSenderService);
        assertThat(assignmentRepository.findById(id).orElseThrow().getRequestedBy()).isEqualTo(master.getId());
    }

    @Test
    void 이미_대기_중이면_409이고_다시_알리지_않는다() {
        requestAndClear();

        assertThatThrownBy(() -> assign(teacher)).isInstanceOf(ResponseStatusException.class);

        verifyNoInteractions(pushSenderService);
    }

    @Test
    void 수락하면_요청한_MASTER와_팀원_전원에게_알린다() {
        Long id = requestAndClear();

        accept(id);

        verifyPush(List.of(master.getId()), "배정 수락", "김교사 선생님이 '지프'", "/projects/" + project.getId(),
                "teacher-assignment-accepted-" + id);
        verifyAdvisorAssigned("김교사");
        verifyNoMoreInteractions(pushSenderService);
        assertThat(projectRepository.findById(project.getId()).orElseThrow().getAdvisorTeacherId()).isEqualTo(teacher.getId());
    }

    @Test
    void 이미_담당인_선생님이_다시_수락하면_요청한_MASTER에게만_알린다() {
        accept(requestAndClear());
        Long id = requestAndClear();

        accept(id);

        verifyPush(List.of(master.getId()), "배정 수락", "김교사 선생님이 '지프'", "/projects/" + project.getId(),
                "teacher-assignment-accepted-" + id);
        verifyNoMoreInteractions(pushSenderService);
    }

    @Test
    void 담당_선생님이_다른_선생님으로_바뀌면_팀원_전원에게_알린다() {
        assign(master);
        Long id = requestAndClear();

        accept(id);

        verifyAdvisorAssigned("김교사");
    }

    @Test
    void 거절하면_요청한_MASTER에게만_사유와_함께_알린다() {
        Long id = requestAndClear();

        reject(id, "일정 100% 불가");

        verifyPush(List.of(master.getId()), "배정 거절", "(사유: 일정 100% 불가)", "/teachers/assign",
                "teacher-assignment-rejected-" + id);
        verifyNoMoreInteractions(pushSenderService);
    }

    @Test
    void 같은_응답을_반복하면_다시_알리지_않는다() {
        Long id = requestAndClear();
        accept(id);
        clearInvocations(pushSenderService);
        accept(id);
        verifyNoInteractions(pushSenderService);

        reject(id, "사유");
        clearInvocations(pushSenderService);
        reject(id, "사유");
        verifyNoInteractions(pushSenderService);
    }

    @Test
    void 요청자가_없는_기존_요청은_MASTER_전원에게_알린다() {
        Long id = assignmentRepository.save(ProjectTeacherAssignment.builder()
                .project(project).teacher(teacher).status(AssignmentStatus.PENDING).build()).getId();

        reject(id, "사유");

        verifyPush(List.of(master.getId(), otherMaster.getId()), "배정 거절", "사유", "/teachers/assign",
                "teacher-assignment-rejected-" + id);
    }

    @Test
    void MASTER가_본인을_배정하면_팀원에게만_알리고_반복하면_알리지_않는다() {
        assign(master);

        verifyAdvisorAssigned("마스터");
        verifyNoMoreInteractions(pushSenderService);

        clearInvocations(pushSenderService);
        assign(master);
        verifyNoInteractions(pushSenderService);
    }

    @Test
    void 본인의_요청이_아니거나_거절_사유가_없으면_알리지_않는다() {
        Long id = requestAndClear();

        assertThatThrownBy(() -> assignmentService.respondToAssignment(id,
                new RespondAssignmentRequest(AssignmentStatus.ACCEPTED, null), auth(otherMaster)))
                .isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> reject(id, " ")).isInstanceOf(ResponseStatusException.class);

        verifyNoInteractions(pushSenderService);
    }

    @Test
    void 커밋_전에는_보내지_않고_롤백되면_보내지_않는다() {
        Long id = requestAndClear();

        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            accept(id);
            verifyNoInteractions(pushSenderService);
            status.setRollbackOnly();
        });

        verifyNoInteractions(pushSenderService);
        assertThat(assignmentRepository.findById(id).orElseThrow().getStatus()).isEqualTo(AssignmentStatus.PENDING);
    }

    @Test
    void 알림_발송이_실패해도_수락은_저장된다() {
        Long id = requestAndClear();
        doThrow(new IllegalStateException("push")).when(pushSenderService)
                .sendBulkNotificationsAsync(any(), anyString(), anyString(), anyString(), anyString());

        accept(id);

        assertThat(assignmentRepository.findById(id).orElseThrow().getStatus()).isEqualTo(AssignmentStatus.ACCEPTED);
    }

    private void verifyAdvisorAssigned(String teacherName) {
        verifyPush(studentIds, "담당 선생님 배정", teacherName + " 선생님이 배정", "/projects/" + project.getId(),
                "advisor-teacher-assigned-" + project.getId());
    }

    private void verifyPush(List<Long> userIds, String title, String body, String targetUrl, String tag) {
        verify(pushSenderService).sendBulkNotificationsAsync(
                argThat(ids -> ids.size() == userIds.size() && ids.containsAll(userIds)),
                contains(title), contains(body), eq(targetUrl), eq(tag));
    }

    private Long request() {
        assign(teacher);
        return assignmentRepository.findTopByTeacherIdOrderByIdDesc(teacher.getId()).orElseThrow().getId();
    }

    private Long requestAndClear() {
        Long id = request();
        clearInvocations(pushSenderService);
        return id;
    }

    private void assign(UserEntity target) {
        adminService.assignTeacherToProject(auth(master), new AssignProjectTeacherRequest(project.getId(), target.getId()));
    }

    private void accept(Long id) {
        assignmentService.respondToAssignment(id, new RespondAssignmentRequest(AssignmentStatus.ACCEPTED, null), auth(teacher));
    }

    private void reject(Long id, String reason) {
        assignmentService.respondToAssignment(id, new RespondAssignmentRequest(AssignmentStatus.REJECTED, reason), auth(teacher));
    }

    private UserEntity saveTeacher(String id, String name, AdminRole adminRole) {
        UserEntity user = new UserEntity(id + "@gsm.hs.kr", name, null, Role.ADMIN);
        user.updateAdminAdditionalInfo(adminRole, name, null, false);
        return userRepository.save(user);
    }

    private Long saveMember(Project target, String id, ClientRole role) {
        UserEntity student = userRepository.save(new UserEntity(id + "@gsm.hs.kr", id, null, Role.USER));
        projectMemberRepository.save(ProjectMember.builder().project(target).userId(student.getId()).role(role).build());
        return student.getId();
    }

    private AuthenticatedUser auth(UserEntity user) {
        return new AuthenticatedUser(user.getId(), user.getEmail(), user.getName(), null, user.getRole(),
                user.getAdminRole(), user.getAdminTeam(), false, null);
    }
}
