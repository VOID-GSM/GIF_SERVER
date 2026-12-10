package com.example.gifserverv2.domain.form.service;

import com.example.gifserverv2.domain.form.dto.request.SubmitFormRequest;
import com.example.gifserverv2.domain.form.dto.request.UpdateSubmitAnswerRequest;
import com.example.gifserverv2.domain.form.dto.request.UpdateSubmitRequest;
import com.example.gifserverv2.domain.form.dto.response.SubmitDetailFormResponse;
import com.example.gifserverv2.domain.form.entity.Form;
import com.example.gifserverv2.domain.form.entity.FormField;
import com.example.gifserverv2.domain.form.repository.FormFieldRepository;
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
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect"
})
@Import({ClientFormService.class, AdminFormService.class, QueryFormService.class, FormFileWriterService.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class FormSubmitCompletenessTest {

    private static final long USER_ID = 100L;

    @Autowired ClientFormService clientFormService;
    @Autowired AdminFormService adminFormService;
    @Autowired FormFileWriterService formFileWriterService;
    @Autowired FormRepository formRepository;
    @Autowired FormFieldRepository formFieldRepository;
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
    void 파일을_올리기_전_제출_건은_빠진_필수_FILE_항목을_알려주고_업로드하면_완료된다() {
        Form form = saveForm(required("소개", FormField.FieldType.TEXT), required("로고", FormField.FieldType.FILE),
                required("배너", FormField.FieldType.FILE));
        Long logo = fieldId(form, "로고");
        Long banner = fieldId(form, "배너");

        Long submitId = clientFormService.submitForm(USER_ID, submitRequest(form, text(form, "소개")));

        SubmitDetailFormResponse mySubmit = clientFormService.getMySubmit(member(), form.getId(), projectId);
        assertThat(mySubmit.complete()).isFalse();
        assertThat(mySubmit.missingRequiredFieldIds()).containsExactly(logo, banner);
        assertThat(adminFormService.getSubmitListByForm(form.getId())).singleElement()
                .satisfies(s -> assertThat(s.missingRequiredFieldIds()).containsExactly(logo, banner));

        formFileWriterService.persistUpload(submitId, logo, "/files/form/logo.png", 10L, "logo.png");
        formFileWriterService.persistUpload(submitId, banner, "/files/form/banner.png", 10L, "banner.png");

        SubmitDetailFormResponse uploaded = clientFormService.getMySubmit(member(), form.getId(), projectId);
        assertThat(uploaded.complete()).isTrue();
        assertThat(uploaded.missingRequiredFieldIds()).isEmpty();
    }

    @Test
    void 답변이_하나도_없는_제출_건도_내_제출과_관리자_목록에_나온다() {
        Form form = saveForm(required("로고", FormField.FieldType.FILE));

        Long submitId = clientFormService.submitForm(USER_ID, submitRequest(form));

        SubmitDetailFormResponse mySubmit = clientFormService.getMySubmit(member(), form.getId(), projectId);
        assertThat(mySubmit.submitId()).isEqualTo(submitId);
        assertThat(mySubmit.answers()).isEmpty();
        assertThat(mySubmit.missingRequiredFieldIds()).containsExactly(fieldId(form, "로고"));
        assertThat(adminFormService.getSubmitListByForm(form.getId())).extracting(SubmitDetailFormResponse::submitId)
                .containsExactly(submitId);
    }

    @Test
    void 파일을_지우면_다시_미완료가_된다() {
        Form form = saveForm(required("로고", FormField.FieldType.FILE));
        Long logo = fieldId(form, "로고");
        Long submitId = clientFormService.submitForm(USER_ID, submitRequest(form));
        formFileWriterService.persistUpload(submitId, logo, "/files/form/logo.png", 10L, "logo.png");

        formFileWriterService.removeAnswer(USER_ID, submitId, logo);

        assertThat(clientFormService.getMySubmit(member(), form.getId(), projectId).missingRequiredFieldIds()).containsExactly(logo);
    }

    @Test
    void 링크로_낸_FILE_항목과_비어_있는_선택_항목은_완료로_본다() {
        Form form = saveForm(required("시연 영상", FormField.FieldType.FILE), optional("비고", FormField.FieldType.TEXT));
        Long video = fieldId(form, "시연 영상");

        clientFormService.submitForm(USER_ID, submitRequest(form,
                new SubmitFormRequest.AnswerRequest(video, "https://youtu.be/x", null, "https://youtu.be/x", null)));

        assertThat(clientFormService.getMySubmit(member(), form.getId(), projectId).complete()).isTrue();
    }

    @Test
    void 필수_TEXT_항목을_요청에서_빼면_400이고_제출되지_않는다() {
        Form form = saveForm(required("소개", FormField.FieldType.TEXT), required("로고", FormField.FieldType.FILE));

        assertBadRequest(() -> clientFormService.submitForm(USER_ID, submitRequest(form)), "'소개' 항목은 필수 입력입니다.");
        assertThat(formSubmitRepository.findAll()).isEmpty();
    }

    @Test
    void 필수_CALENDAR_항목을_요청에서_빼면_400이다() {
        Form form = saveForm(required("일정", FormField.FieldType.CALENDAR));

        assertBadRequest(() -> clientFormService.submitForm(USER_ID, submitRequest(form)), "'일정' 항목은 필수 입력입니다.");
    }

    @Test
    void 수정할_때_필수_TEXT_항목을_빼면_400이고_기존_답변은_유지된다() {
        Form form = saveForm(required("소개", FormField.FieldType.TEXT), optional("비고", FormField.FieldType.TEXT));
        Long submitId = clientFormService.submitForm(USER_ID, submitRequest(form, text(form, "소개")));

        assertBadRequest(() -> clientFormService.updateSubmit(USER_ID, new UpdateSubmitRequest(submitId,
                        List.of(new UpdateSubmitAnswerRequest(fieldId(form, "비고"), "비고", null, null, null, null)))),
                "'소개' 항목은 필수 입력입니다.");
        assertThat(clientFormService.getMySubmit(member(), form.getId(), projectId).complete()).isTrue();
    }

    @Test
    void 수정할_때_새로_올릴_FILE_항목은_빼도_되고_빠진_항목으로_알려준다() {
        Form form = saveForm(required("소개", FormField.FieldType.TEXT), required("로고", FormField.FieldType.FILE));
        Long logo = fieldId(form, "로고");
        Long submitId = clientFormService.submitForm(USER_ID, submitRequest(form, text(form, "소개")));
        formFileWriterService.persistUpload(submitId, logo, "/files/form/logo.png", 10L, "logo.png");

        clientFormService.updateSubmit(USER_ID, new UpdateSubmitRequest(submitId,
                List.of(new UpdateSubmitAnswerRequest(fieldId(form, "소개"), "고친 소개", null, null, null, null))));

        assertThat(clientFormService.getMySubmit(member(), form.getId(), projectId).missingRequiredFieldIds()).containsExactly(logo);
    }

    @Test
    void 나중에_필수가_된_항목은_빈_텍스트나_filePath_없는_FILE이면_미완료다() {
        Form form = saveForm(optional("비고", FormField.FieldType.TEXT), optional("시연 영상", FormField.FieldType.FILE));
        Long note = fieldId(form, "비고");
        Long video = fieldId(form, "시연 영상");
        clientFormService.submitForm(USER_ID, submitRequest(form,
                new SubmitFormRequest.AnswerRequest(note, " ", null, null, null),
                new SubmitFormRequest.AnswerRequest(video, "https://youtu.be/x", null, null, null)));

        for (FormField field : formFieldRepository.findAllById(List.of(note, video))) {
            field.update(field.getTitle(), null, field.getType(), field.getOrderIndex(), null, true);
            formFieldRepository.save(field);
        }

        assertThat(clientFormService.getMySubmit(member(), form.getId(), projectId).missingRequiredFieldIds()).containsExactly(note, video);
    }

    @Test
    void 일정_답변이_있으면_필수_CALENDAR_항목은_완료다() {
        Form form = saveForm(required("일정", FormField.FieldType.CALENDAR));
        Long calendar = fieldId(form, "일정");

        clientFormService.submitForm(USER_ID, submitRequest(form, new SubmitFormRequest.AnswerRequest(calendar, null,
                List.of(new SubmitFormRequest.CalendarEventRequest("기획", LocalDate.now().toString(),
                        LocalDate.now().toString(), "#FF8A00")), null, null)));

        assertThat(clientFormService.getMySubmit(member(), form.getId(), projectId).complete()).isTrue();
    }

    private void assertBadRequest(Runnable action, String message) {
        assertThatThrownBy(action::run)
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> {
                    ResponseStatusException ex = (ResponseStatusException) e;
                    assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(ex.getReason()).isEqualTo(message);
                });
    }

    private static AuthenticatedUser member() {
        return new AuthenticatedUser(USER_ID, "leader@gsm.hs.kr", "팀장", "2101", Role.USER, null, null, false, ClientRole.LEADER);
    }

    private SubmitFormRequest submitRequest(Form form, SubmitFormRequest.AnswerRequest... answers) {
        return new SubmitFormRequest(form.getId(), projectId, List.of(answers));
    }

    private SubmitFormRequest.AnswerRequest text(Form form, String fieldTitle) {
        return new SubmitFormRequest.AnswerRequest(fieldId(form, fieldTitle), fieldTitle + " 답변", null, null, null);
    }

    private Long fieldId(Form form, String title) {
        return form.getFields().stream().filter(f -> f.getTitle().equals(title)).findFirst().orElseThrow().getId();
    }

    private Form saveForm(FieldSpec... specs) {
        Form form = Form.builder()
                .title("로고/소개/배너 제출")
                .deadline(LocalDateTime.now().plusDays(3))
                .announced(true)
                .fields(new ArrayList<>())
                .build();
        for (int i = 0; i < specs.length; i++) {
            form.getFields().add(FormField.builder()
                    .form(form)
                    .title(specs[i].title())
                    .type(specs[i].type())
                    .orderIndex(i)
                    .required(specs[i].required())
                    .build());
        }
        return formRepository.save(form);
    }

    private static FieldSpec required(String title, FormField.FieldType type) {
        return new FieldSpec(title, type, true);
    }

    private static FieldSpec optional(String title, FormField.FieldType type) {
        return new FieldSpec(title, type, false);
    }

    private record FieldSpec(String title, FormField.FieldType type, boolean required) {
    }
}
