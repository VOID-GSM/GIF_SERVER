package com.example.gifserverv2.domain.retrospective.service;

import com.example.gifserverv2.global.file.FileStorageService;
import com.example.gifserverv2.domain.user.service.PublicProfileGuard;
import com.example.gifserverv2.domain.project.entity.Project;
import com.example.gifserverv2.domain.project.entity.ProjectMember;
import com.example.gifserverv2.domain.project.repository.ProjectMemberRepository;
import com.example.gifserverv2.domain.project.repository.ProjectRepository;
import com.example.gifserverv2.domain.retrospective.dto.request.CreateRetrospectiveRequest;
import com.example.gifserverv2.domain.retrospective.entity.RetrospectiveCategory;
import com.example.gifserverv2.domain.retrospective.entity.RetrospectiveVisibility;
import com.example.gifserverv2.domain.retrospective.repository.RetrospectiveBookmarkRepository;
import com.example.gifserverv2.domain.retrospective.repository.RetrospectiveRepository;
import com.example.gifserverv2.domain.user.entity.ClientRole;
import com.example.gifserverv2.domain.user.entity.Role;
import com.example.gifserverv2.domain.user.entity.UserEntity;
import com.example.gifserverv2.domain.user.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect"
})
@Import({RetrospectiveService.class, PublicProfileGuard.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class RetrospectiveBookmarkConcurrencyTest {

    private static final int READERS = 5;

    @Autowired RetrospectiveService service;
    @MockitoBean FileStorageService fileStorageService;
    @Autowired RetrospectiveRepository retrospectiveRepository;
    @Autowired RetrospectiveBookmarkRepository bookmarkRepository;
    @Autowired ProjectRepository projectRepository;
    @Autowired ProjectMemberRepository projectMemberRepository;
    @Autowired UserRepository userRepository;

    private Long authorId;
    private final List<Long> readerIds = new ArrayList<>();

    @BeforeEach
    void setUp() {
        Project project = projectRepository.save(Project.builder().name("GIF").teamName("더모먼트").build());
        authorId = userRepository.save(new UserEntity("a@gsm.hs.kr", "홍길동", "2101", Role.USER)).getId();
        projectMemberRepository.save(ProjectMember.builder()
                .project(project).userId(authorId).role(ClientRole.LEADER).build());
        for (int i = 0; i < READERS; i++) {
            readerIds.add(userRepository.save(new UserEntity("r" + i + "@gsm.hs.kr", "독자" + i, "220" + i, Role.USER)).getId());
        }
    }

    @AfterEach
    void tearDown() {
        bookmarkRepository.deleteAll();
        retrospectiveRepository.deleteAll();
        projectMemberRepository.deleteAll();
        projectRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    void 여러_사용자가_동시에_북마크해도_북마크_수가_빠지지_않는다() throws Exception {
        Long id = service.create(authorId, new CreateRetrospectiveRequest(
                RetrospectiveCategory.RETROSPECTIVE, RetrospectiveVisibility.PUBLIC, "회고", "내용", null, List.of()));
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(READERS);
        List<Future<?>> results = new ArrayList<>();
        try {
            for (Long readerId : readerIds) {
                results.add(executor.submit(() -> {
                    start.await();
                    service.toggleBookmark(readerId, id);
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> result : results) {
                result.get(30, TimeUnit.SECONDS);
            }
        } finally {
            executor.shutdownNow();
        }

        assertThat(bookmarkRepository.count()).isEqualTo(READERS);
        assertThat(retrospectiveRepository.findById(id).orElseThrow().getBookmarkCount()).isEqualTo(READERS);
    }
}
