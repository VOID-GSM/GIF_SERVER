package com.example.gifserverv2.domain.coin.service;

import com.example.gifserverv2.domain.coin.entity.CoinAccount;
import com.example.gifserverv2.domain.coin.repository.CoinAccountRepository;
import com.example.gifserverv2.domain.coin.repository.RewardedCommitRepository;
import com.example.gifserverv2.domain.coin.service.GithubFetchService.PushedCommit;
import com.example.gifserverv2.domain.user.entity.Role;
import com.example.gifserverv2.domain.user.entity.UserEntity;
import com.example.gifserverv2.domain.user.repository.UserRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.orm.jpa.EntityManagerHolder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willAnswer;

/**
 * 웹 요청처럼 요청 하나가 영속성 컨텍스트를 공유하는(OSIV) 상태에서 동기화한다. (#495)
 * H2 로는 MySQL REPEATABLE READ 의 스냅샷 문제를 재현할 수 없어서, 지급 이력을 READ COMMITTED 로 읽는지 따로 확인한다.
 */
@DataJpaTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect"
})
@Import({CoinSyncService.class, CoinService.class, CoinAccountOpener.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class CoinSyncConcurrencyTest {

    private static final List<PushedCommit> COMMITS =
            List.of(new PushedCommit("a", "fp-a"), new PushedCommit("b", "fp-b"));

    @Autowired CoinSyncService coinSyncService;
    @Autowired CoinService coinService;
    @Autowired UserRepository userRepository;
    @Autowired CoinAccountRepository coinAccountRepository;
    @MockitoSpyBean RewardedCommitRepository rewardedCommitRepository;
    @Autowired EntityManagerFactory entityManagerFactory;
    @Autowired PlatformTransactionManager transactionManager;
    @MockitoBean GithubFetchService githubFetchService;

    private final ExecutorService executor = Executors.newFixedThreadPool(2);
    private Long userId;

    @BeforeEach
    void setUp() {
        UserEntity user = new UserEntity("student@gsm.hs.kr", "홍길동", "2101", Role.USER);
        user.connectGithub("octocat", null, "token", Instant.parse("2026-11-01T00:00:00Z"));
        userId = userRepository.save(user).getId();
    }

    @AfterEach
    void tearDown() {
        executor.shutdownNow();
        rewardedCommitRepository.deleteAll();
        coinAccountRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    void 같은_사용자의_동기화가_겹쳐도_모두_성공하고_커밋은_한_번만_지급한다() throws Exception {
        coinService.lockAccount(userId);
        CountDownLatch fetched = new CountDownLatch(2);
        CountDownLatch accountLocked = new CountDownLatch(1);
        given(githubFetchService.fetchPushedCommits(eq("octocat"), eq("token"), any())).willAnswer(invocation -> {
            fetched.countDown();
            assertThat(accountLocked.await(10, TimeUnit.SECONDS)).isTrue();
            return COMMITS;
        });

        Future<Integer> first = executor.submit(this::syncAsWebRequest);
        Future<Integer> second = executor.submit(this::syncAsWebRequest);
        assertThat(fetched.await(10, TimeUnit.SECONDS)).isTrue();
        // 두 요청이 모두 지급 트랜잭션을 시작해 계좌 락을 기다리게 한 뒤 풀어 준다
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            coinService.lockAccount(userId);
            accountLocked.countDown();
            sleep(1_000);
        });

        assertThat(List.of(first.get(20, TimeUnit.SECONDS), second.get(20, TimeUnit.SECONDS)))
                .containsExactlyInAnyOrder(20, 0);
        assertThat(rewardedCommitRepository.findAll()).hasSize(2);
        assertBalance(20);
    }

    @Test
    void GitHub를_조회하는_동안_다른_요청이_지급한_코인을_덮어쓰지_않는다() throws Exception {
        given(githubFetchService.fetchPushedCommits(eq("octocat"), eq("token"), any())).willAnswer(invocation -> {
            executor.submit(() -> coinService.earn(userId, 5)).get(10, TimeUnit.SECONDS);
            return COMMITS;
        });

        assertThat(syncAsWebRequest()).isEqualTo(20);

        assertBalance(25);
    }

    @Test
    void 지급_이력은_락을_기다리는_동안_커밋된_내용이_보이도록_READ_COMMITTED로_읽는다() {
        AtomicReference<Integer> isolationLevel = new AtomicReference<>();
        given(githubFetchService.fetchPushedCommits(eq("octocat"), eq("token"), any())).willReturn(COMMITS);
        willAnswer(invocation -> {
            isolationLevel.set(TransactionSynchronizationManager.getCurrentTransactionIsolationLevel());
            return List.of();
        }).given(rewardedCommitRepository).findAlreadyRewarded(any(), any(), any());

        syncAsWebRequest();

        assertThat(isolationLevel.get()).isEqualTo(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    private int syncAsWebRequest() {
        EntityManager entityManager = entityManagerFactory.createEntityManager();
        TransactionSynchronizationManager.bindResource(entityManagerFactory, new EntityManagerHolder(entityManager));
        try {
            return coinSyncService.syncCommitCoins(userId);
        } finally {
            TransactionSynchronizationManager.unbindResource(entityManagerFactory);
            entityManager.close();
        }
    }

    private void assertBalance(int expected) {
        assertThat(coinAccountRepository.findAll()).singleElement()
                .extracting(CoinAccount::getBalance).isEqualTo(expected);
        assertThat(userRepository.findById(userId).orElseThrow().getCoinBalance()).isEqualTo(expected);
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
