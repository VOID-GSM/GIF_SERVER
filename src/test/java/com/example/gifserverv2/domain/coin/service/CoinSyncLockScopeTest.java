package com.example.gifserverv2.domain.coin.service;

import com.example.gifserverv2.domain.coin.entity.CoinAccount;
import com.example.gifserverv2.domain.coin.repository.CoinAccountRepository;
import com.example.gifserverv2.domain.coin.repository.RewardedCommitRepository;
import com.example.gifserverv2.domain.coin.service.GithubFetchService.PushedCommit;
import com.example.gifserverv2.domain.user.entity.Role;
import com.example.gifserverv2.domain.user.entity.UserEntity;
import com.example.gifserverv2.domain.user.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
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

import java.time.Instant;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;

@DataJpaTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect"
})
@Import({CoinSyncService.class, CoinService.class, CoinAccountOpener.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class CoinSyncLockScopeTest {

    @Autowired CoinSyncService coinSyncService;
    @Autowired CoinService coinService;
    @Autowired UserRepository userRepository;
    @Autowired CoinAccountRepository coinAccountRepository;
    @Autowired RewardedCommitRepository rewardedCommitRepository;
    @MockitoBean GithubFetchService githubFetchService;

    private Long userId;

    @BeforeEach
    void setUp() {
        UserEntity user = new UserEntity("student@gsm.hs.kr", "홍길동", "2101", Role.USER);
        user.connectGithub("octocat", null, "token", Instant.parse("2026-11-01T00:00:00Z"));
        userId = userRepository.save(user).getId();
    }

    @AfterEach
    void tearDown() {
        rewardedCommitRepository.deleteAll();
        coinAccountRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    void GitHub를_조회하는_동안_코인_계좌가_잠겨_있지_않아_다른_지급이_기다리지_않는다() {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            given(githubFetchService.fetchPushedCommits(eq("octocat"), eq("token"), any())).willAnswer(invocation -> {
                // 동기화가 계좌를 잠근 채 GitHub 를 부르면 이 지급은 락 대기 시간 초과로 실패한다
                executor.submit(() -> coinService.earn(userId, 5)).get(5, TimeUnit.SECONDS);
                return List.of(new PushedCommit("a", "fp-a"), new PushedCommit("b", "fp-b"));
            });

            int earned = coinSyncService.syncCommitCoins(userId);

            assertThat(earned).isEqualTo(20);
            assertThat(account().getBalance()).isEqualTo(25);
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void GitHub_호출이_실패하면_지급도_동기화_시각도_바뀌지_않는다() {
        given(githubFetchService.fetchPushedCommits(eq("octocat"), eq("token"), any()))
                .willThrow(new ResponseStatusException(HttpStatus.BAD_GATEWAY, "GitHub 통신 실패"));

        assertThatThrownBy(() -> coinSyncService.syncCommitCoins(userId))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.BAD_GATEWAY));

        assertThat(rewardedCommitRepository.findAll()).isEmpty();
        assertThat(account().getBalance()).isZero();
        assertThat(account().getLastCommitSyncedAt()).isNull();
    }

    private CoinAccount account() {
        return coinAccountRepository.findAll().stream()
                .filter(account -> account.getUserId().equals(userId))
                .findFirst()
                .orElseThrow();
    }
}
