package com.example.gifserverv2.domain.form.service;

import com.example.gifserverv2.domain.form.dto.request.UpdateFormRequest;
import com.example.gifserverv2.domain.form.entity.FormField;
import com.example.gifserverv2.domain.form.repository.FormFieldAnswerRepository;
import com.example.gifserverv2.domain.form.repository.FormRepository;
import com.example.gifserverv2.domain.form.repository.FormSubmitRepository;
import com.example.gifserverv2.domain.project.repository.ProjectMemberRepository;
import com.example.gifserverv2.domain.project.repository.ProjectRepository;
import com.example.gifserverv2.domain.push.service.PushSenderService;
import com.example.gifserverv2.domain.user.repository.UserRepository;
import com.example.gifserverv2.global.file.FileStorageService;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

@DataJpaTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect"
})
class AdminFormServiceUpdateFieldTest {

    private static final Long ADMIN_ID = 1L;
    private static final Long FORM_ID = 1L;
    private static final Long ANSWERED_FIELD_ID = 1L;
    private static final Long UNANSWERED_FIELD_ID = 2L;

    @Autowired EntityManager em;
    @Autowired FormRepository formRepository;
    @Autowired FormSubmitRepository formSubmitRepository;
    @Autowired FormFieldAnswerRepository formFieldAnswerRepository;
    @Autowired ProjectRepository projectRepository;
    @Autowired ProjectMemberRepository projectMemberRepository;
    @Autowired UserRepository userRepository;

    AdminFormService adminFormService;

    @BeforeEach
    void setUp() {
        adminFormService = new AdminFormService(formRepository, formSubmitRepository, formFieldAnswerRepository,
                new QueryFormService(formRepository), projectRepository, projectMemberRepository, userRepository,
                mock(PushSenderService.class), mock(FileStorageService.class));

        insert("insert into users(id, email, name, role, admin_role, grade_head, student_council) values (1, 'admin@gsm.hs.kr', '선생님', 'ADMIN', 'MASTER', false, false)");
        insert("insert into form(id, title, deadline, announced, created_at) values (1, '계획서', dateadd('DAY', 1, now()), true, now())");
        insert("insert into form_field(id, form_id, title, type, order_index, required) values (1, 1, '주제', 'TEXT', 0, true)");
        insert("insert into form_field(id, form_id, title, type, order_index, required) values (2, 1, '참고 자료', 'TEXT', 1, false)");
        insert("insert into form_submit(id, form_id, project_id, submitted_by_user_id, submitted_at) values (1, 1, 1, 1, now())");
        insert("insert into form_field_answer(id, form_submit_id, form_field_id, text_answer) values (1, 1, 1, '아이디어')");
        em.clear();
    }

    @Test
    void 제출된_답변이_있는_항목을_빼고_수정하면_409이고_항목은_남는다() {
        UpdateFormRequest request = request(List.of(field(UNANSWERED_FIELD_ID, "참고 자료", false)));

        assertThatThrownBy(() -> adminFormService.updateForm(ADMIN_ID, FORM_ID, request))
                .isInstanceOfSatisfying(ResponseStatusException.class, e -> {
                    assertThat(e.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(e.getReason()).isEqualTo("'주제' 항목은 제출된 답변이 있어 삭제할 수 없습니다.");
                });

        em.clear();
        assertThat(em.find(FormField.class, ANSWERED_FIELD_ID)).isNotNull();
    }

    @Test
    void 답변이_없는_항목은_삭제할_수_있다() {
        adminFormService.updateForm(ADMIN_ID, FORM_ID, request(List.of(field(ANSWERED_FIELD_ID, "주제", true))));
        em.flush();
        em.clear();

        assertThat(em.find(FormField.class, UNANSWERED_FIELD_ID)).isNull();
        assertThat(em.find(FormField.class, ANSWERED_FIELD_ID)).isNotNull();
    }

    @Test
    void 답변이_있는_항목도_남겨_두면_내용은_수정할_수_있다() {
        adminFormService.updateForm(ADMIN_ID, FORM_ID, request(List.of(
                field(ANSWERED_FIELD_ID, "프로젝트 주제", true),
                field(UNANSWERED_FIELD_ID, "참고 자료", false))));
        em.flush();
        em.clear();

        assertThat(em.find(FormField.class, ANSWERED_FIELD_ID).getTitle()).isEqualTo("프로젝트 주제");
    }

    private UpdateFormRequest request(List<UpdateFormRequest.FieldRequest> fields) {
        return new UpdateFormRequest("계획서", null, LocalDateTime.now().plusDays(1), null, fields);
    }

    private UpdateFormRequest.FieldRequest field(Long id, String title, boolean required) {
        return new UpdateFormRequest.FieldRequest(id, title, null, FormField.FieldType.TEXT, id.intValue(), null, required);
    }

    private void insert(String sql) {
        em.createNativeQuery(sql).executeUpdate();
    }
}
