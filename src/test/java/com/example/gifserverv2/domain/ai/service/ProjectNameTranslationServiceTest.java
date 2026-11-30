package com.example.gifserverv2.domain.ai.service;

import com.example.gifserverv2.domain.ai.service.AiTranslationService.NameToTransliterate;
import com.example.gifserverv2.domain.project.entity.NameTranslationJpaEntity;
import com.example.gifserverv2.domain.project.entity.NameTranslationKind;
import com.example.gifserverv2.domain.project.event.ProjectNameTranslationRequestedEvent;
import com.example.gifserverv2.domain.project.event.ProjectNameTranslationRequestedEvent.Name;
import com.example.gifserverv2.domain.project.repository.NameTranslationJpaRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.ResourceAccessException;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@DataJpaTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect"
})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class ProjectNameTranslationServiceTest {

    private static final Long PROJECT_ID = 1L;
    private static final Name TEXAS = new Name(NameTranslationKind.TITLE, "텍사스");
    private static final Name HAKYUNG = new Name(NameTranslationKind.PERSON, "이하경");

    @Autowired NameTranslationJpaRepository repository;
    @Autowired PlatformTransactionManager transactionManager;

    AiTranslationService translationService = mock(AiTranslationService.class);
    ProjectTranslationServiceTest.MutableClock clock =
            new ProjectTranslationServiceTest.MutableClock(Instant.parse("2026-11-30T00:00:00Z"));
    ProjectNameTranslationService service;

    @BeforeEach
    void setUp() {
        service = new ProjectNameTranslationService(repository, translationService, transactionManager, clock);
        given(translationService.isAvailable()).willReturn(true);
    }

    @AfterEach
    void tearDown() {
        repository.deleteAll();
    }

    private List<NameTranslationJpaEntity> saved() {
        return repository.findAll();
    }

    @Test
    void 이름들을_한_번에_요청해_종류와_원문별로_저장한다() {
        given(translationService.transliterateNamesToJapanese(List.of(
                new NameToTransliterate("0", NameTranslationKind.TITLE, "텍사스"),
                new NameToTransliterate("1", NameTranslationKind.PERSON, "이하경"))))
                .willReturn(Map.of("0", "テキサス", "1", "イ・ハギョン"));

        service.translateNames(PROJECT_ID, List.of(TEXAS, HAKYUNG, TEXAS));

        assertThat(saved())
                .extracting(NameTranslationJpaEntity::getKind, NameTranslationJpaEntity::getSource,
                        NameTranslationJpaEntity::getTranslatedJa, NameTranslationJpaEntity::getSourceHash)
                .containsExactlyInAnyOrder(
                        tuple(NameTranslationKind.TITLE, "텍사스", "テキサス",
                                NameTranslationJpaEntity.sourceHash(NameTranslationKind.TITLE, "텍사스")),
                        tuple(NameTranslationKind.PERSON, "이하경", "イ・ハギョン",
                                NameTranslationJpaEntity.sourceHash(NameTranslationKind.PERSON, "이하경")));
        verify(translationService, times(1)).transliterateNamesToJapanese(anyList());
    }

    @Test
    void 이미_저장된_이름은_다시_요청하지_않는다() {
        repository.save(new NameTranslationJpaEntity(NameTranslationKind.TITLE, "텍사스", "テキサス", clock.instant()));
        given(translationService.transliterateNamesToJapanese(anyList())).willReturn(Map.of("0", "イ・ハギョン"));

        service.translateNames(PROJECT_ID, List.of(TEXAS, HAKYUNG));

        verify(translationService).transliterateNamesToJapanese(
                List.of(new NameToTransliterate("0", NameTranslationKind.PERSON, "이하경")));
        assertThat(saved()).hasSize(2);
    }

    @Test
    void 모두_저장돼_있으면_OpenAI를_부르지_않는다() {
        repository.save(new NameTranslationJpaEntity(NameTranslationKind.TITLE, "텍사스", "テキサス", clock.instant()));

        service.translateNames(PROJECT_ID, List.of(TEXAS));

        verify(translationService, never()).transliterateNamesToJapanese(anyList());
    }

    @Test
    void 한글이_없는_이름은_요청하지_않는다() {
        service.translateNames(PROJECT_ID, List.of(new Name(NameTranslationKind.TITLE, "GIF")));

        verify(translationService, never()).transliterateNamesToJapanese(anyList());
    }

    @Test
    void 같은_이름을_동시에_요청하면_OpenAI는_한_번만_부른다() throws Exception {
        CountDownLatch called = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        given(translationService.transliterateNamesToJapanese(anyList())).willAnswer(invocation -> {
            called.countDown();
            release.await(5, TimeUnit.SECONDS);
            return Map.of("0", "イ・ハギョン");
        });

        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            Future<?> first = executor.submit(() -> service.translateNames(PROJECT_ID, List.of(HAKYUNG)));
            assertThat(called.await(5, TimeUnit.SECONDS)).isTrue();

            service.translateNames(2L, List.of(HAKYUNG));
            release.countDown();
            first.get(5, TimeUnit.SECONDS);
        } finally {
            executor.shutdownNow();
        }

        verify(translationService, times(1)).transliterateNamesToJapanese(anyList());
        assertThat(saved()).hasSize(1);
    }

    @Test
    void 호출에_실패하면_저장하지_않고_잠시_동안은_다시_시도하지_않는다() {
        given(translationService.transliterateNamesToJapanese(anyList()))
                .willThrow(new ResourceAccessException("timeout"))
                .willReturn(Map.of("0", "テキサス"));

        service.translateNames(PROJECT_ID, List.of(TEXAS));
        service.translateNames(PROJECT_ID, List.of(TEXAS));

        assertThat(saved()).isEmpty();
        verify(translationService, times(1)).transliterateNamesToJapanese(anyList());

        clock.advance(ProjectNameTranslationService.RETRY_AFTER_FAILURE.plusSeconds(1));
        service.translateNames(PROJECT_ID, List.of(TEXAS));

        assertThat(saved()).extracting(NameTranslationJpaEntity::getTranslatedJa).containsExactly("テキサス");
    }

    @Test
    void 검증을_통과하지_못한_이름은_저장하지_않고_그_이름만_잠시_다시_시도하지_않는다() {
        given(translationService.transliterateNamesToJapanese(anyList())).willReturn(Map.of("0", "テキサス"));

        service.translateNames(PROJECT_ID, List.of(TEXAS, HAKYUNG));
        service.translateNames(PROJECT_ID, List.of(HAKYUNG));

        assertThat(saved()).extracting(NameTranslationJpaEntity::getSource).containsExactly("텍사스");
        verify(translationService, times(1)).transliterateNamesToJapanese(anyList());
    }

    @Test
    void 다른_서버가_먼저_저장해_unique에_걸려도_예외를_던지지_않는다() {
        given(translationService.transliterateNamesToJapanese(anyList())).willAnswer(invocation -> {
            repository.save(new NameTranslationJpaEntity(NameTranslationKind.TITLE, "텍사스", "テキサス", clock.instant()));
            return Map.of("0", "テキサス", "1", "イ・ハギョン");
        });

        service.translateNames(PROJECT_ID, List.of(TEXAS, HAKYUNG));

        assertThat(saved()).extracting(NameTranslationJpaEntity::getSource).containsExactly("텍사스");
    }

    @Test
    void 저장_중_DB_오류가_나면_잠시_동안은_다시_시도하지_않는다() {
        NameTranslationJpaRepository failingRepository = mock(NameTranslationJpaRepository.class);
        given(failingRepository.findAllBySourceHashIn(any())).willReturn(List.of());
        given(failingRepository.saveAll(anyList())).willThrow(new QueryTimeoutException("db down"));
        given(translationService.transliterateNamesToJapanese(anyList())).willReturn(Map.of("0", "テキサス"));
        ProjectNameTranslationService failingService =
                new ProjectNameTranslationService(failingRepository, translationService, transactionManager, clock);

        failingService.translateNames(PROJECT_ID, List.of(TEXAS));
        failingService.translateNames(PROJECT_ID, List.of(TEXAS));

        verify(translationService, times(1)).transliterateNamesToJapanese(anyList());
    }

    @Test
    void OpenAI_키가_없으면_요청하지_않는다() {
        given(translationService.isAvailable()).willReturn(false);

        service.onNameTranslationRequested(new ProjectNameTranslationRequestedEvent(PROJECT_ID, List.of(TEXAS)));

        verify(translationService, never()).transliterateNamesToJapanese(any());
    }

    @Test
    void 같은_종류와_원문은_unique_제약으로_한_번만_저장된다() {
        repository.save(new NameTranslationJpaEntity(NameTranslationKind.TITLE, "VOID 햇살", "VOID ヘッサル", clock.instant()));
        repository.save(new NameTranslationJpaEntity(NameTranslationKind.TITLE, "Void 햇살", "Void ヘッサル", clock.instant()));
        repository.save(new NameTranslationJpaEntity(NameTranslationKind.PERSON, "VOID 햇살", "VOID・ヘッサル", clock.instant()));

        assertThatThrownBy(() -> repository.saveAndFlush(
                new NameTranslationJpaEntity(NameTranslationKind.TITLE, "VOID 햇살", "ボイド ヘッサル", clock.instant())))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(saved()).hasSize(3);
    }
}
