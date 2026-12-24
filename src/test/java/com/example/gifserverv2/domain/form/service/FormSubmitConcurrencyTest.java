package com.example.gifserverv2.domain.form.service;

import com.example.gifserverv2.domain.form.dto.request.SubmitFormRequest;
import com.example.gifserverv2.domain.form.entity.Form;
import com.example.gifserverv2.domain.form.entity.FormSubmit;
import com.example.gifserverv2.domain.form.repository.FormRepository;
import com.example.gifserverv2.domain.form.repository.FormSubmitRepository;
import com.example.gifserverv2.domain.project.entity.Project;
import com.example.gifserverv2.domain.project.entity.ProjectMember;
import com.example.gifserverv2.domain.project.repository.ProjectMemberRepository;
import com.example.gifserverv2.domain.project.repository.ProjectRepository;
import com.example.gifserverv2.domain.push.service.PushSenderService;
import com.example.gifserverv2.domain.user.entity.ClientRole;
import com.example.gifserverv2.global.file.FileStorageService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect"
})
@Import({ClientFormService.class, QueryFormService.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class FormSubmitConcurrencyTest {

    private static final int THREADS = 5;

    @Autowired ClientFormService clientFormService;
    @Autowired FormRepository formRepository;
    @Autowired FormSubmitRepository formSubmitRepository;
    @Autowired ProjectRepository projectRepository;
    @Autowired ProjectMemberRepository projectMemberRepository;
    @MockitoBean PushSenderService pushSenderService;
    @MockitoBean FileStorageService fileStorageService;

    private Long projectId;
    private final List<Long> memberIds = new ArrayList<>();

    @BeforeEach
    void setUp() {
        // 같은 H2 를 쓰는 다른 테스트가 남긴 제출 행을 세지 않도록 비우고 시작한다
        formSubmitRepository.deleteAll();
        formRepository.deleteAll();
        Project project = projectRepository.save(Project.builder().name("지프").teamName("헬로로").build());
        projectId = project.getId();
        for (long userId = 100; userId < 100 + THREADS; userId++) {
            projectMemberRepository.save(ProjectMember.builder().project(project).userId(userId)
                    .role(userId == 100 ? ClientRole.LEADER : ClientRole.MEMBER).build());
            memberIds.add(userId);
        }
    }

    @AfterEach
    void tearDown() {
        formSubmitRepository.deleteAll();
        formRepository.deleteAll();
        projectMemberRepository.deleteAll();
        projectRepository.deleteAll();
    }

    @Test
    void 같은_팀원들이_동시에_제출해도_제출_건은_하나이고_나머지는_409다() throws Exception {
        Form form = formRepository.save(Form.builder()
                .title("기획서 제출")
                .deadline(LocalDateTime.now().plusDays(3))
                .announced(true)
                .fields(new ArrayList<>())
                .build());
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(THREADS);
        List<Future<Boolean>> results = new ArrayList<>();
        try {
            for (Long userId : memberIds) {
                results.add(executor.submit(() -> {
                    start.await();
                    try {
                        clientFormService.submitForm(userId, new SubmitFormRequest(form.getId(), projectId, List.of()));
                        return true;
                    } catch (ResponseStatusException e) {
                        assertThat(e.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
                        return false;
                    }
                }));
            }
            start.countDown();
            int succeeded = 0;
            for (Future<Boolean> result : results) {
                if (result.get(30, TimeUnit.SECONDS)) {
                    succeeded++;
                }
            }
            assertThat(succeeded).isEqualTo(1);
        } finally {
            executor.shutdownNow();
        }
        assertThat(formSubmitRepository.findAll()).hasSize(1);
    }

    @Test
    void 같은_양식_같은_팀의_제출_행은_DB에서_하나만_허용한다() {
        Form form = formRepository.save(Form.builder()
                .title("기획서 제출")
                .deadline(LocalDateTime.now().plusDays(3))
                .announced(true)
                .fields(new ArrayList<>())
                .build());
        formSubmitRepository.saveAndFlush(FormSubmit.builder()
                .form(form).projectId(projectId).submittedByUserId(100L).build());

        assertThatThrownBy(() -> formSubmitRepository.saveAndFlush(FormSubmit.builder()
                .form(form).projectId(projectId).submittedByUserId(101L).build()))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("UK_FORM_SUBMIT_FORM_PROJECT");
    }
}
