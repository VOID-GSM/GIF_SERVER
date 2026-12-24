package com.example.gifserverv2.domain.form.service;

import com.example.gifserverv2.domain.form.dto.request.SubmitFormRequest;
import com.example.gifserverv2.domain.form.entity.Form;
import com.example.gifserverv2.domain.form.entity.FormField;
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
import org.springframework.mock.web.MockMultipartFile;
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
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DataJpaTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect"
})
@Import({FormFileService.class, FormFileWriterService.class, ClientFormService.class, QueryFormService.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class FormUploadFieldTest {

    private static final long USER_ID = 100L;
    private static final String FIELD_NOT_IN_FORM = "해당 양식에 존재하지 않는 항목입니다.";

    @Autowired FormFileService formFileService;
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
        when(fileStorageService.save(any(), anyString())).thenReturn("/files/form/logo.png");
    }

    @Test
    void 다른_양식의_항목으로_업로드하면_400이고_파일을_저장하지_않는다() {
        Form submitted = saveFileForm("기획서 제출");
        Form other = saveFileForm("발표 자료 제출");
        Long submitId = submit(submitted);

        assertBadRequest(() -> formFileService.uploadFile(USER_ID, submitId, fileFieldId(other), pngFile()));

        verify(fileStorageService, never()).save(any(), anyString());
        assertThat(formFieldAnswerRepository.findAllByFormSubmitId(submitId)).isEmpty();
    }

    @Test
    void 저장_단계에서도_다른_양식의_항목이면_400이다() {
        Form submitted = saveFileForm("기획서 제출");
        Form other = saveFileForm("발표 자료 제출");
        Long submitId = submit(submitted);

        assertBadRequest(() -> formFileWriterService.persistUpload(
                submitId, fileFieldId(other), "/files/form/logo.png", 10L, "logo.png"));

        assertThat(formFieldAnswerRepository.findAllByFormSubmitId(submitId)).isEmpty();
    }

    @Test
    void 제출한_양식의_항목이면_업로드한다() {
        Form submitted = saveFileForm("기획서 제출");
        Long submitId = submit(submitted);

        formFileService.uploadFile(USER_ID, submitId, fileFieldId(submitted), pngFile());

        assertThat(formFieldAnswerRepository.findAllByFormSubmitId(submitId)).hasSize(1);
    }

    @Test
    void 제출할_때_다른_양식의_항목에_답하면_400이고_제출_건이_생기지_않는다() {
        Form submitted = saveFileForm("기획서 제출");
        Form other = saveFileForm("발표 자료 제출");

        assertBadRequest(() -> clientFormService.submitForm(USER_ID, new SubmitFormRequest(submitted.getId(), projectId,
                List.of(new SubmitFormRequest.AnswerRequest(fileFieldId(other), "답", null, null, null)))));

        assertThat(formSubmitRepository.existsByFormIdAndProjectId(submitted.getId(), projectId)).isFalse();
    }

    private Long submit(Form form) {
        return clientFormService.submitForm(USER_ID, new SubmitFormRequest(form.getId(), projectId, List.of()));
    }

    private Form saveFileForm(String title) {
        Form form = Form.builder()
                .title(title)
                .deadline(LocalDateTime.now().plusDays(3))
                .announced(true)
                .fields(new ArrayList<>())
                .build();
        form.getFields().add(FormField.builder()
                .form(form)
                .title("파일")
                .type(FormField.FieldType.FILE)
                .orderIndex(0)
                .required(false)
                .build());
        return formRepository.save(form);
    }

    private static Long fileFieldId(Form form) {
        return form.getFields().get(0).getId();
    }

    private static MockMultipartFile pngFile() {
        return new MockMultipartFile("file", "logo.png", "image/png", new byte[]{1, 2, 3});
    }

    private void assertBadRequest(Runnable action) {
        assertThatThrownBy(action::run)
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> {
                    ResponseStatusException ex = (ResponseStatusException) e;
                    assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(ex.getReason()).isEqualTo(FIELD_NOT_IN_FORM);
                });
    }
}
