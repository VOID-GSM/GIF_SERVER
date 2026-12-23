package com.example.gifserverv2.domain.form.service;

import com.example.gifserverv2.domain.form.dto.request.SubmitFormRequest;
import com.example.gifserverv2.domain.form.dto.request.UpdateSubmitAnswerRequest;
import com.example.gifserverv2.domain.form.dto.request.UpdateSubmitRequest;
import com.example.gifserverv2.domain.form.entity.Form;
import com.example.gifserverv2.domain.form.entity.FormField;
import com.example.gifserverv2.domain.form.entity.FormFieldAnswer;
import com.example.gifserverv2.domain.form.repository.FormFieldAnswerRepository;
import com.example.gifserverv2.domain.form.repository.FormRepository;
import com.example.gifserverv2.domain.form.repository.FormSubmitRepository;
import com.example.gifserverv2.domain.project.entity.Project;
import com.example.gifserverv2.domain.project.entity.ProjectMember;
import com.example.gifserverv2.domain.project.repository.ProjectMemberRepository;
import com.example.gifserverv2.domain.project.repository.ProjectRepository;
import com.example.gifserverv2.domain.push.service.PushSenderService;
import com.example.gifserverv2.domain.user.entity.ClientRole;
import com.example.gifserverv2.global.file.FileStorageService;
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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

@DataJpaTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect"
})
@Import({FormFileService.class, FormFileWriterService.class, ClientFormService.class, QueryFormService.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class FormFilePathValidationTest {

    private static final long USER_ID = 100L;
    private static final String BASE_URL = "https://api.gif.test/files/";
    private static final String UPLOADED = BASE_URL + "form/uploaded.png";
    private static final String OTHER_TEAM_FILE = BASE_URL + "form/other-team.png";
    private static final String TRAVERSAL = BASE_URL + "../../app/app.jar";
    private static final String EXTERNAL_LINK = "https://drive.google.com/file/d/abc";
    private static final String INVALID_FILE_PATH = "업로드한 파일 경로가 올바르지 않습니다.";

    @Autowired FormFileWriterService formFileWriterService;
    @Autowired ClientFormService clientFormService;
    @Autowired FormRepository formRepository;
    @Autowired FormSubmitRepository formSubmitRepository;
    @Autowired FormFieldAnswerRepository formFieldAnswerRepository;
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
        when(fileStorageService.isStoredFileUrl(any())).thenAnswer(inv -> {
            String url = inv.getArgument(0);
            return url != null && url.startsWith(BASE_URL);
        });
        when(fileStorageService.save(any(), anyString())).thenReturn(UPLOADED);
    }

    @Test
    void 제출할_때_서버_저장소_경로를_보내면_400이다() {
        Form form = saveForm(FormField.FieldType.FILE);

        assertInvalidFilePath(() -> clientFormService.submitForm(USER_ID,
                new SubmitFormRequest(form.getId(), projectId, List.of(
                        new SubmitFormRequest.AnswerRequest(fieldId(form), null, null, TRAVERSAL, null)))));

        assertThat(formSubmitRepository.findAll()).isEmpty();
    }

    @Test
    void 제출할_때_TEXT_항목에_서버_저장소_경로를_보내도_400이다() {
        Form form = saveForm(FormField.FieldType.TEXT);

        assertInvalidFilePath(() -> clientFormService.submitForm(USER_ID,
                new SubmitFormRequest(form.getId(), projectId, List.of(
                        new SubmitFormRequest.AnswerRequest(fieldId(form), "답변", null, OTHER_TEAM_FILE, null)))));
    }

    @Test
    void 제출할_때_외부_링크는_그대로_저장한다() {
        Form form = saveForm(FormField.FieldType.FILE);

        Long submitId = clientFormService.submitForm(USER_ID,
                new SubmitFormRequest(form.getId(), projectId, List.of(
                        new SubmitFormRequest.AnswerRequest(fieldId(form), EXTERNAL_LINK, null, EXTERNAL_LINK, null))));

        assertThat(formFieldAnswerRepository.findAllByFormSubmitId(submitId))
                .extracting(FormFieldAnswer::getFilePath)
                .containsExactly(EXTERNAL_LINK);
    }

    @Test
    void 수정할_때_업로드한_경로를_그대로_보내면_유지한다() {
        Form form = saveForm(FormField.FieldType.FILE);
        Long submitId = submitEmpty(form);
        formFileWriterService.persistUpload(submitId, fieldId(form), UPLOADED, 10L, "uploaded.png");

        clientFormService.updateSubmit(USER_ID, new UpdateSubmitRequest(submitId, List.of(
                new UpdateSubmitAnswerRequest(fieldId(form), null, null, UPLOADED, 10L, "uploaded.png"))));

        assertThat(formFieldAnswerRepository.findAllByFormSubmitId(submitId))
                .extracting(FormFieldAnswer::getFilePath)
                .containsExactly(UPLOADED);
    }

    @Test
    void 수정할_때_업로드하지_않은_서버_저장소_경로로_바꾸면_400이고_기존_답변을_유지한다() {
        Form form = saveForm(FormField.FieldType.FILE);
        Long submitId = submitEmpty(form);
        formFileWriterService.persistUpload(submitId, fieldId(form), UPLOADED, 10L, "uploaded.png");

        assertInvalidFilePath(() -> clientFormService.updateSubmit(USER_ID, new UpdateSubmitRequest(submitId, List.of(
                new UpdateSubmitAnswerRequest(fieldId(form), null, null, OTHER_TEAM_FILE, 10L, "x.png")))));

        assertThat(formFieldAnswerRepository.findAllByFormSubmitId(submitId))
                .extracting(FormFieldAnswer::getFilePath)
                .containsExactly(UPLOADED);
    }

    @Test
    void 수정할_때_외부_링크로_바꿀_수_있다() {
        Form form = saveForm(FormField.FieldType.FILE);
        Long submitId = submitEmpty(form);
        formFileWriterService.persistUpload(submitId, fieldId(form), UPLOADED, 10L, "uploaded.png");

        clientFormService.updateSubmit(USER_ID, new UpdateSubmitRequest(submitId, List.of(
                new UpdateSubmitAnswerRequest(fieldId(form), EXTERNAL_LINK, null, EXTERNAL_LINK, null, null))));

        assertThat(formFieldAnswerRepository.findAllByFormSubmitId(submitId))
                .extracting(FormFieldAnswer::getFilePath)
                .containsExactly(EXTERNAL_LINK);
    }

    private Long submitEmpty(Form form) {
        return clientFormService.submitForm(USER_ID, new SubmitFormRequest(form.getId(), projectId, List.of()));
    }

    private Form saveForm(FormField.FieldType type) {
        Form form = Form.builder()
                .title("기획서 제출")
                .deadline(LocalDateTime.now().plusDays(3))
                .announced(true)
                .fields(new ArrayList<>())
                .build();
        form.getFields().add(FormField.builder()
                .form(form)
                .title("파일")
                .type(type)
                .orderIndex(0)
                .required(false)
                .build());
        return formRepository.save(form);
    }

    private static Long fieldId(Form form) {
        return form.getFields().get(0).getId();
    }

    private void assertInvalidFilePath(Runnable action) {
        assertThatThrownBy(action::run)
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> {
                    ResponseStatusException ex = (ResponseStatusException) e;
                    assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(ex.getReason()).isEqualTo(INVALID_FILE_PATH);
                });
    }
}
