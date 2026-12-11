package com.example.gifserverv2.domain.form.service;

import com.example.gifserverv2.domain.form.dto.response.SubmitDetailFormResponse;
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

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

@DataJpaTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect"
})
class AdminFormServiceSubmitListTest {

    @Autowired EntityManager em;
    @Autowired FormRepository formRepository;
    @Autowired FormSubmitRepository formSubmitRepository;
    @Autowired ProjectRepository projectRepository;
    @Autowired ProjectMemberRepository projectMemberRepository;
    @Autowired UserRepository userRepository;

    AdminFormService adminFormService;

    @BeforeEach
    void setUp() {
        adminFormService = new AdminFormService(formRepository, formSubmitRepository,
                new QueryFormService(formRepository), projectRepository, projectMemberRepository, userRepository,
                mock(PushSenderService.class), mock(FileStorageService.class));
    }

    @Test
    void 삭제된_항목을_가리키는_답변이_있어도_제출_목록을_조회하고_그_답변은_빼고_보여준다() {
        insert("SET REFERENTIAL_INTEGRITY FALSE");
        insert("insert into form(id, title, deadline, announced, created_at) values (1, '계획서', dateadd('DAY', 1, now()), true, now())");
        insert("insert into form_field(id, form_id, title, type, order_index, required) values (1, 1, '주제', 'TEXT', 0, true)");
        insert("insert into form_submit(id, form_id, project_id, submitted_by_user_id, submitted_at) values (1, 1, 1, 1, now())");
        insert("insert into form_field_answer(id, form_submit_id, form_field_id, text_answer) values (1, 1, 1, '아이디어')");
        insert("insert into form_field_answer(id, form_submit_id, form_field_id, text_answer) values (2, 1, 77, '삭제된 항목 답변')");
        insert("SET REFERENTIAL_INTEGRITY TRUE");
        em.clear();

        List<SubmitDetailFormResponse> submits = adminFormService.getSubmitListByForm(1L);

        assertThat(submits).hasSize(1);
        assertThat(submits.get(0).answers())
                .extracting(SubmitDetailFormResponse.AnswerResponse::fieldId,
                        SubmitDetailFormResponse.AnswerResponse::textAnswer)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(1L, "아이디어"));
        assertThat(submits.get(0).complete()).isTrue();
    }

    private void insert(String sql) {
        em.createNativeQuery(sql).executeUpdate();
    }
}
