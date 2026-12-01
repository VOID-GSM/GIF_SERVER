package com.example.gifserverv2.domain.project.service;

import com.example.gifserverv2.domain.project.entity.Project;
import com.example.gifserverv2.domain.project.entity.ProjectTeacherAssignment;
import com.example.gifserverv2.domain.project.repository.ProjectMemberRepository;
import com.example.gifserverv2.domain.push.entity.PushMessageTemplate;
import com.example.gifserverv2.domain.push.event.PushAfterCommitEvent;
import com.example.gifserverv2.domain.user.entity.AdminRole;
import com.example.gifserverv2.domain.user.entity.UserEntity;
import com.example.gifserverv2.domain.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@RequiredArgsConstructor
class TeacherAssignmentNotifier {

    private final ApplicationEventPublisher eventPublisher;
    private final ProjectMemberRepository projectMemberRepository;
    private final UserRepository userRepository;

    void notifyRequested(ProjectTeacherAssignment assignment) {
        Project project = assignment.getProject();
        PushMessageTemplate template = PushMessageTemplate.TEACHER_ASSIGNMENT_REQUESTED;
        publish(List.of(assignment.getTeacher().getId()), template,
                template.formatBody(project.getName(), project.getTeamName()),
                template.formatTargetUrl(),
                template.formatTag(assignment.getId()));
    }

    void notifyAccepted(ProjectTeacherAssignment assignment) {
        Project project = assignment.getProject();
        PushMessageTemplate template = PushMessageTemplate.TEACHER_ASSIGNMENT_ACCEPTED;
        publish(findRequesterIds(assignment), template,
                template.formatBody(assignment.getTeacher().getName(), project.getName()),
                template.formatTargetUrl(project.getId()),
                template.formatTag(assignment.getId()));
        notifyAdvisorAssigned(project, assignment.getTeacher());
    }

    void notifyRejected(ProjectTeacherAssignment assignment) {
        PushMessageTemplate template = PushMessageTemplate.TEACHER_ASSIGNMENT_REJECTED;
        publish(findRequesterIds(assignment), template,
                template.formatBody(assignment.getTeacher().getName(), assignment.getProject().getName(),
                        assignment.getRejectReason()),
                template.formatTargetUrl(),
                template.formatTag(assignment.getId()));
    }

    void notifyAdvisorAssigned(Project project, UserEntity teacher) {
        PushMessageTemplate template = PushMessageTemplate.ADVISOR_TEACHER_ASSIGNED;
        publish(projectMemberRepository.findUserIdsByProjectId(project.getId()), template,
                template.formatBody(project.getName(), teacher.getName()),
                template.formatTargetUrl(project.getId()),
                template.formatTag(project.getId()));
    }

    private List<Long> findRequesterIds(ProjectTeacherAssignment assignment) {
        if (assignment.getRequestedBy() != null) {
            return List.of(assignment.getRequestedBy());
        }
        return userRepository.findUserIdsByAdminRole(AdminRole.MASTER);
    }

    private void publish(List<Long> userIds, PushMessageTemplate template, String body, String targetUrl, String tag) {
        if (userIds.isEmpty()) return;
        eventPublisher.publishEvent(new PushAfterCommitEvent(userIds, template, body, targetUrl, tag));
    }
}
