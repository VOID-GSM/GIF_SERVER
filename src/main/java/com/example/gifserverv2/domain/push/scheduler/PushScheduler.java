package com.example.gifserverv2.domain.push.scheduler;

import com.example.gifserverv2.domain.form.entity.CalendarEvent;
import com.example.gifserverv2.domain.form.entity.Form;
import com.example.gifserverv2.domain.form.repository.CalendarEventRepository;
import com.example.gifserverv2.domain.form.repository.FormRepository;
import com.example.gifserverv2.domain.form.repository.FormSubmitRepository;
import com.example.gifserverv2.domain.project.entity.Project;
import com.example.gifserverv2.domain.project.entity.ProjectMember;
import com.example.gifserverv2.domain.project.repository.ProjectMemberRepository;
import com.example.gifserverv2.domain.project.repository.ProjectRepository;
import com.example.gifserverv2.domain.push.entity.PushMessageTemplate;
import com.example.gifserverv2.domain.push.entity.PushOptions;
import com.example.gifserverv2.domain.push.service.PushSenderService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 대상 조회만 읽기 전용 트랜잭션에서 하고, 전송은 트랜잭션 밖에서 한다.
 * 전송 중 알림 이력 저장·만료 구독 삭제는 Repository 의 쓰기 트랜잭션으로 각각 커밋된다. (#373)
 */
@Slf4j
@Component
public class PushScheduler {

    private final FormRepository formRepository;
    private final FormSubmitRepository formSubmitRepository;
    private final ProjectMemberRepository projectMemberRepository;
    private final PushSenderService pushSenderService;
    private final ProjectRepository projectRepository;
    private final CalendarEventRepository calendarEventRepository;
    private final TransactionTemplate readOnlyTransaction;

    public PushScheduler(FormRepository formRepository,
                         FormSubmitRepository formSubmitRepository,
                         ProjectMemberRepository projectMemberRepository,
                         PushSenderService pushSenderService,
                         ProjectRepository projectRepository,
                         CalendarEventRepository calendarEventRepository,
                         PlatformTransactionManager transactionManager) {
        this.formRepository = formRepository;
        this.formSubmitRepository = formSubmitRepository;
        this.projectMemberRepository = projectMemberRepository;
        this.pushSenderService = pushSenderService;
        this.projectRepository = projectRepository;
        this.calendarEventRepository = calendarEventRepository;
        this.readOnlyTransaction = new TransactionTemplate(transactionManager);
        this.readOnlyTransaction.setReadOnly(true);
    }

    @Scheduled(cron = "0 0 * * * *")
    public void sendFormDeadlineNotifications() {
        send(readOnlyTransaction.execute(status -> collectFormDeadlineNotifications(LocalDateTime.now())));
    }

    @Scheduled(cron = "0 0 9 * * *")
    public void sendCurrentPeriodScheduleNotifications() {
        send(readOnlyTransaction.execute(status -> collectCurrentPeriodScheduleNotifications(LocalDate.now())));
    }

    private void send(List<PendingPush> pushes) {
        if (pushes == null) return;
        for (PendingPush push : pushes) {
            pushSenderService.sendBulkNotifications(push.userIds(), push.title(), push.body(), push.targetUrl(),
                    push.tag(), push.options());
        }
    }

    List<PendingPush> collectFormDeadlineNotifications(LocalDateTime now) {
        List<PendingPush> pushes = new ArrayList<>();

        List<Form> activeForms = formRepository.findAllByAnnouncedTrueAndDeadlineAfter(now.minusHours(2));
        if (activeForms.isEmpty()) return pushes;

        List<Project> allProjects = projectRepository.findAll();
        if (allProjects.isEmpty()) return pushes;

        List<Long> formIds = activeForms.stream().map(Form::getId).toList();
        List<Long> projectIds = allProjects.stream().map(Project::getId).toList();

        Set<String> submittedKeySet = formSubmitRepository.findAllByFormIdIn(formIds).stream()
                .map(submit -> submit.getForm().getId() + "-" + submit.getProjectId())
                .collect(Collectors.toSet());

        Map<Long, List<Long>> projectUserIdsMap = projectMemberRepository.findAllByProjectIdIn(projectIds).stream()
                .collect(Collectors.groupingBy(
                        member -> member.getProject().getId(),
                        Collectors.mapping(ProjectMember::getUserId, Collectors.toList())
                ));

        for (Form form : activeForms) {
            long hoursLeft = Math.round(Duration.between(now, form.getDeadline()).toMinutes() / 60.0);

            PushMessageTemplate template = deadlineTemplate(hoursLeft);
            if (template == null) {
                continue;
            }

            String title = template.getTitle();
            String body = template.formatBody(form.getTitle());
            String targetUrl = template.formatTargetUrl(form.getId());
            String tag = template.formatTag(form.getId());
            PushOptions options = deadlineOptions(template, form.getId(), Duration.between(now, form.getDeadline()));

            List<Project> targetProjects = (form.getTargetGrade() == null)
                    ? allProjects
                    : allProjects.stream().filter(p -> form.getTargetGrade().equals(p.getGrade())).toList();

            for (Project project : targetProjects) {
                String key = form.getId() + "-" + project.getId();

                if (!submittedKeySet.contains(key)) {
                    List<Long> targetUserIds = projectUserIdsMap.getOrDefault(project.getId(), List.of());
                    if (!targetUserIds.isEmpty()) {
                        pushes.add(new PendingPush(targetUserIds, title, body, targetUrl, tag, options));
                    }
                }
            }
        }
        return pushes;
    }

    static PushMessageTemplate deadlineTemplate(long hoursLeft) {
        return switch ((int) hoursLeft) {
            case 72 -> PushMessageTemplate.DEADLINE_3_DAYS;
            case 24 -> PushMessageTemplate.DEADLINE_1_DAY;
            case 5 -> PushMessageTemplate.DEADLINE_5_HOURS;
            case 1 -> PushMessageTemplate.DEADLINE_1_HOUR;
            case -1 -> PushMessageTemplate.DEADLINE_MISSED;
            default -> null;
        };
    }

    /**
     * hoursLeft 는 반올림이라 "1시간 전" 알림이 마감 30분 전에 나갈 수도 있다.
     * 마감 전 알림이 마감 이후에 도착하지 않도록 TTL 을 마감까지 남은 시간으로 제한한다.
     * 같은 양식의 마감 알림은 topic 을 같게 두어, 오프라인이었다가 접속해도 마지막 단계 알림만 오게 한다.
     */
    static PushOptions deadlineOptions(PushMessageTemplate template, Long formId, Duration untilDeadline) {
        PushOptions options = template.getPushOptions().withTopic("form-deadline-" + formId);
        if (template == PushMessageTemplate.DEADLINE_MISSED) {
            return options;
        }
        return options.withTtlAtMost(untilDeadline);
    }

    List<PendingPush> collectCurrentPeriodScheduleNotifications(LocalDate today) {
        List<PendingPush> pushes = new ArrayList<>();

        List<CalendarEvent> activeEvents = calendarEventRepository.findAllActiveEventsOnDate(today);
        if (activeEvents.isEmpty()) return pushes;

        List<Long> projectIds = activeEvents.stream()
                .map(event -> event.getFormFieldAnswer().getFormSubmit().getProjectId())
                .distinct()
                .toList();

        Map<Long, Project> projectMap = projectRepository.findAllById(projectIds).stream()
                .collect(Collectors.toMap(Project::getId, p -> p));

        Map<Long, List<Long>> projectUserIdsMap = projectMemberRepository.findAllByProjectIdIn(projectIds).stream()
                .collect(Collectors.groupingBy(
                        member -> member.getProject().getId(),
                        Collectors.mapping(ProjectMember::getUserId, Collectors.toList())
                ));

        for (CalendarEvent event : activeEvents) {
            Long projectId = event.getFormFieldAnswer().getFormSubmit().getProjectId();

            Project project = projectMap.get(projectId);
            if (project == null) continue;

            List<Long> memberUserIds = projectUserIdsMap.getOrDefault(projectId, List.of());
            if (memberUserIds.isEmpty()) continue;

            String startDateStr = event.getStartDate().toString();
            String endDateStr = event.getEndDate().toString();

            pushes.add(new PendingPush(
                    memberUserIds,
                    PushMessageTemplate.SCHEDULE_CURRENT_PERIOD.getTitle(),
                    PushMessageTemplate.SCHEDULE_CURRENT_PERIOD.formatBody(
                            project.getName(),
                            event.getEventName(),
                            startDateStr,
                            endDateStr
                    ),
                    PushMessageTemplate.SCHEDULE_CURRENT_PERIOD.formatTargetUrl(projectId),
                    PushMessageTemplate.SCHEDULE_CURRENT_PERIOD.formatTag(event.getId(), today),
                    PushOptions.DEFAULT
            ));
        }
        return pushes;
    }

    record PendingPush(List<Long> userIds, String title, String body, String targetUrl, String tag,
                       PushOptions options) {
    }
}