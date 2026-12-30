package com.example.gifserverv2.domain.form.service;

import com.example.gifserverv2.domain.form.dto.request.SubmitFormRequest;
import com.example.gifserverv2.domain.form.dto.request.UpdateSubmitAnswerRequest;
import com.example.gifserverv2.domain.form.dto.request.UpdateSubmitRequest;
import com.example.gifserverv2.domain.form.dto.response.ListFormResponse;
import com.example.gifserverv2.domain.form.dto.response.SubmitDetailFormResponse;
import com.example.gifserverv2.domain.form.entity.Form;
import com.example.gifserverv2.domain.form.entity.FormField;
import com.example.gifserverv2.domain.form.entity.FormSubmit;
import com.example.gifserverv2.domain.form.repository.FormRepository;
import com.example.gifserverv2.domain.form.repository.FormSubmitRepository;
import com.example.gifserverv2.domain.project.entity.Project;
import com.example.gifserverv2.domain.project.entity.ProjectMember;
import com.example.gifserverv2.domain.project.repository.ProjectMemberRepository;
import com.example.gifserverv2.domain.project.repository.ProjectRepository;
import com.example.gifserverv2.domain.push.service.PushSenderService;
import com.example.gifserverv2.domain.user.entity.ClientRole;
import com.example.gifserverv2.domain.user.entity.Role;
import com.example.gifserverv2.global.file.FileStorageService;
import com.example.gifserverv2.global.security.AuthenticatedUser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect"
})
@Import({ClientFormService.class, QueryFormService.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class FormSubmitDeadlineComplianceTest {

    private static final long USER_ID = 100L;

    @Autowired ClientFormService clientFormService;
    @Autowired FormRepository formRepository;
    @Autowired FormSubmitRepository formSubmitRepository;
    @Autowired ProjectRepository projectRepository;
    @Autowired ProjectMemberRepository projectMemberRepository;
    @MockitoBean PushSenderService pushSenderService;
    @MockitoBean FileStorageService fileStorageService;

    private Long projectId;

    @BeforeEach
    void setUp() {
        formSubmitRepository.deleteAll();
        formRepository.deleteAll();
        projectMemberRepository.deleteAll();
        projectRepository.deleteAll();
        Project project = projectRepository.save(Project.builder().name("지프").teamName("헬로로").build());
        projectId = project.getId();
        projectMemberRepository.save(ProjectMember.builder().project(project).userId(USER_ID)
                .role(ClientRole.LEADER).build());
    }

    @Test
    void 마감_전에_제출하고_마감_뒤에_수정해도_마감_준수가_유지되고_수정_시각만_바뀐다() {
        Form form = saveForm(LocalDateTime.now().plusDays(1));
        Long submitId = clientFormService.submitForm(USER_ID, new SubmitFormRequest(form.getId(), projectId,
                List.of(new SubmitFormRequest.AnswerRequest(fieldId(form), "처음 소개", null, null, null))));
        submittedHoursAgo(submitId, 2);
        moveDeadline(form, LocalDateTime.now().minusHours(1));
        SubmitDetailFormResponse submitted = clientFormService.getMySubmit(member(), form.getId(), projectId);

        clientFormService.updateSubmit(USER_ID, new UpdateSubmitRequest(submitId,
                List.of(new UpdateSubmitAnswerRequest(fieldId(form), "고친 소개", null, null, null, null))));

        SubmitDetailFormResponse updated = clientFormService.getMySubmit(member(), form.getId(), projectId);
        assertThat(updated.deadlineComplied()).isTrue();
        assertThat(updated.submittedAt()).isEqualTo(submitted.submittedAt());
        assertThat(updated.lastModifiedAt()).isAfter(submitted.lastModifiedAt());
        assertThat(clientFormService.getAnnouncedForms(member(), projectId)).singleElement()
                .extracting(ListFormResponse::deadlineComplied).isEqualTo(true);
    }

    @Test
    void 처음_제출하면_수정_시각은_제출_시각과_같다() {
        Form form = saveForm(LocalDateTime.now().plusDays(1));
        clientFormService.submitForm(USER_ID, new SubmitFormRequest(form.getId(), projectId,
                List.of(new SubmitFormRequest.AnswerRequest(fieldId(form), "소개", null, null, null))));

        SubmitDetailFormResponse submitted = clientFormService.getMySubmit(member(), form.getId(), projectId);
        assertThat(submitted.lastModifiedAt()).isEqualTo(submitted.submittedAt());
    }

    @Test
    void 마감_뒤에_처음_제출하면_미준수다() {
        Form form = saveForm(LocalDateTime.now().minusHours(1));
        clientFormService.submitForm(USER_ID, new SubmitFormRequest(form.getId(), projectId,
                List.of(new SubmitFormRequest.AnswerRequest(fieldId(form), "늦은 소개", null, null, null))));

        assertThat(clientFormService.getMySubmit(member(), form.getId(), projectId).deadlineComplied()).isFalse();
    }

    private void submittedHoursAgo(Long submitId, long hours) {
        FormSubmit submit = formSubmitRepository.findById(submitId).orElseThrow();
        LocalDateTime submittedAt = LocalDateTime.now().minusHours(hours);
        ReflectionTestUtils.setField(submit, "submittedAt", submittedAt);
        ReflectionTestUtils.setField(submit, "lastModifiedAt", submittedAt);
        formSubmitRepository.save(submit);
    }

    private void moveDeadline(Form form, LocalDateTime deadline) {
        Form saved = formRepository.findById(form.getId()).orElseThrow();
        ReflectionTestUtils.setField(saved, "deadline", deadline);
        formRepository.save(saved);
    }

    private Form saveForm(LocalDateTime deadline) {
        Form form = Form.builder()
                .title("기획서 제출")
                .deadline(deadline)
                .announced(true)
                .fields(new ArrayList<>())
                .build();
        form.getFields().add(FormField.builder()
                .form(form)
                .title("소개")
                .type(FormField.FieldType.TEXT)
                .orderIndex(0)
                .required(true)
                .build());
        return formRepository.save(form);
    }

    private static Long fieldId(Form form) {
        return form.getFields().get(0).getId();
    }

    private static AuthenticatedUser member() {
        return new AuthenticatedUser(USER_ID, "leader@gsm.hs.kr", "팀장", "2101", Role.USER, null, null, false, ClientRole.LEADER);
    }
}
