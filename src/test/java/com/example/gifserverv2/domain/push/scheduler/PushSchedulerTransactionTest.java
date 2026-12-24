package com.example.gifserverv2.domain.push.scheduler;

import com.example.gifserverv2.domain.form.entity.CalendarEvent;
import com.example.gifserverv2.domain.form.entity.Form;
import com.example.gifserverv2.domain.form.entity.FormFieldAnswer;
import com.example.gifserverv2.domain.form.entity.FormSubmit;
import com.example.gifserverv2.domain.form.repository.CalendarEventRepository;
import com.example.gifserverv2.domain.form.repository.FormRepository;
import com.example.gifserverv2.domain.form.repository.FormSubmitRepository;
import com.example.gifserverv2.domain.project.entity.Project;
import com.example.gifserverv2.domain.project.entity.ProjectMember;
import com.example.gifserverv2.domain.project.repository.ProjectMemberRepository;
import com.example.gifserverv2.domain.project.repository.ProjectRepository;
import com.example.gifserverv2.domain.push.entity.PushMessageTemplate;
import com.example.gifserverv2.domain.push.service.PushSenderService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * 마감 알림 전송이 읽기 전용 트랜잭션이 끝난 뒤, 트랜잭션 밖에서 일어나는지 확인한다. (#373)
 */
class PushSchedulerTransactionTest {

    private final FormRepository formRepository = mock(FormRepository.class);
    private final FormSubmitRepository formSubmitRepository = mock(FormSubmitRepository.class);
    private final ProjectMemberRepository projectMemberRepository = mock(ProjectMemberRepository.class);
    private final PushSenderService pushSenderService = mock(PushSenderService.class);
    private final ProjectRepository projectRepository = mock(ProjectRepository.class);
    private final CalendarEventRepository calendarEventRepository = mock(CalendarEventRepository.class);
    private final PlatformTransactionManager transactionManager = mock(PlatformTransactionManager.class);
    private final TransactionStatus transactionStatus = mock(TransactionStatus.class);

    private PushScheduler scheduler;

    @BeforeEach
    void setUp() {
        given(transactionManager.getTransaction(any())).willReturn(transactionStatus);
        scheduler = new PushScheduler(formRepository, formSubmitRepository, projectMemberRepository,
                pushSenderService, projectRepository, calendarEventRepository, transactionManager);
    }

    @Test
    void 마감_알림은_읽기_전용_트랜잭션을_커밋한_뒤에_보낸다() {
        Form form = Form.builder()
                .id(7L)
                .title("중간 회고")
                .deadline(LocalDateTime.now().plusHours(72).plusMinutes(1))
                .createdAt(LocalDateTime.now())
                .build();
        Project project = Project.builder().id(3L).name("팀").build();
        ProjectMember member = ProjectMember.builder().project(project).userId(11L).build();
        given(formRepository.findAllByAnnouncedTrueAndDeadlineAfter(any())).willReturn(List.of(form));
        given(projectRepository.findAll()).willReturn(List.of(project));
        given(formSubmitRepository.findAllByFormIdIn(List.of(7L))).willReturn(List.of());
        given(projectMemberRepository.findAllByProjectIdIn(List.of(3L))).willReturn(List.of(member));

        scheduler.sendFormDeadlineNotifications();

        ArgumentCaptor<TransactionDefinition> definition = ArgumentCaptor.forClass(TransactionDefinition.class);
        InOrder order = inOrder(transactionManager, pushSenderService);
        order.verify(transactionManager).getTransaction(definition.capture());
        order.verify(transactionManager).commit(transactionStatus);
        order.verify(pushSenderService).sendBulkNotifications(eq(List.of(11L)),
                eq(PushMessageTemplate.DEADLINE_3_DAYS.getTitle()), any(), eq("/form/7/submit"), any(), any());
        assertThat(definition.getValue().isReadOnly()).isTrue();
    }

    @Test
    void 보낼_대상이_없으면_전송하지_않는다() {
        given(formRepository.findAllByAnnouncedTrueAndDeadlineAfter(any())).willReturn(List.of());

        scheduler.sendFormDeadlineNotifications();

        verify(transactionManager).commit(transactionStatus);
        verify(pushSenderService, never()).sendBulkNotifications(anyList(), any(), any(), any(), any(), any());
    }

    @Test
    void 일정_알림도_읽기_전용_트랜잭션을_커밋한_뒤에_보낸다() {
        LocalDate today = LocalDate.now();
        Project project = Project.builder().id(3L).name("팀").build();
        FormSubmit submit = FormSubmit.builder().id(5L).projectId(3L).build();
        FormFieldAnswer answer = FormFieldAnswer.builder().id(8L).formSubmit(submit).build();
        CalendarEvent event = CalendarEvent.builder().id(9L).formFieldAnswer(answer).projectId(3L)
                .eventName("개발").startDate(today.minusDays(1)).endDate(today.plusDays(1)).build();
        given(calendarEventRepository.findAllActiveEventsOnDate(any())).willReturn(List.of(event));
        given(projectRepository.findAllById(List.of(3L))).willReturn(List.of(project));
        given(projectMemberRepository.findAllByProjectIdIn(List.of(3L)))
                .willReturn(List.of(ProjectMember.builder().project(project).userId(11L).build()));

        scheduler.sendCurrentPeriodScheduleNotifications();

        ArgumentCaptor<TransactionDefinition> definition = ArgumentCaptor.forClass(TransactionDefinition.class);
        InOrder order = inOrder(transactionManager, pushSenderService);
        order.verify(transactionManager).getTransaction(definition.capture());
        order.verify(transactionManager).commit(transactionStatus);
        order.verify(pushSenderService).sendBulkNotifications(eq(List.of(11L)),
                eq(PushMessageTemplate.SCHEDULE_CURRENT_PERIOD.getTitle()), any(), eq("/projects/3"), any(), any());
        assertThat(definition.getValue().isReadOnly()).isTrue();
    }
}
