package com.example.gifserverv2.domain.coin.service;

import com.example.gifserverv2.domain.coin.repository.CoinAccountRepository;
import com.example.gifserverv2.domain.user.entity.Role;
import com.example.gifserverv2.domain.user.entity.UserEntity;
import com.example.gifserverv2.domain.user.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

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
@Import({CoinService.class, CoinAccountOpener.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class CoinServiceTest {

    @Autowired CoinService coinService;
    @Autowired CoinAccountRepository coinAccountRepository;
    @Autowired UserRepository userRepository;
    @Autowired PlatformTransactionManager transactionManager;

    Long userId;

    @BeforeEach
    void setUp() {
        userId = userRepository.save(new UserEntity("student@gsm.hs.kr", "홍길동", "2101", Role.USER)).getId();
    }

    @AfterEach
    void tearDown() {
        coinAccountRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    void 계좌가_없는_사용자에게_동시에_지급해도_계좌는_하나이고_모두_더해진다() throws Exception {
        int threads = 5;
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        List<Future<?>> results = new ArrayList<>();
        try {
            for (int i = 0; i < threads; i++) {
                results.add(executor.submit(() -> {
                    start.await();
                    coinService.earn(userId, 10);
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

        assertThat(coinAccountRepository.findAll()).hasSize(1);
        assertThat(coinAccountRepository.findAll().get(0).getBalance()).isEqualTo(50);
    }

    @Test
    void 영_코인_지급은_코인_계좌를_만들지_않는다() {
        coinService.earn(userId, 0);

        assertThat(coinAccountRepository.findAll()).isEmpty();
    }

    @Test
    void 음수_코인_지급은_예외가_나고_코인_계좌를_만들지_않는다() {
        assertThatThrownBy(() -> coinService.earn(userId, -10))
                .isInstanceOf(IllegalArgumentException.class);

        assertThat(coinAccountRepository.findAll()).isEmpty();
    }

    @Test
    void 지급하면_계좌_잔액과_프로필_잔액이_함께_저장된다() {
        coinService.earn(userId, 30);

        assertThat(coinAccountRepository.findAll()).singleElement()
                .satisfies(account -> assertThat(account.getBalance()).isEqualTo(30));
        assertThat(userRepository.findById(userId).orElseThrow().getCoinBalance()).isEqualTo(30);
    }

    @Test
    void 같은_트랜잭션에서_잠근_계좌로_지급하면_계좌_잔액과_프로필_잔액이_함께_저장된다() {
        new TransactionTemplate(transactionManager)
                .executeWithoutResult(status -> coinService.earn(coinService.lockAccount(userId), 20));

        assertThat(coinAccountRepository.findAll()).singleElement()
                .satisfies(account -> assertThat(account.getBalance()).isEqualTo(20));
        assertThat(userRepository.findById(userId).orElseThrow().getCoinBalance()).isEqualTo(20);
    }

    @Test
    void 잠근_계좌로_지급은_트랜잭션_밖에서_부르면_예외가_난다() {
        assertThatThrownBy(() -> coinService.earn(coinService.lockAccount(userId), 20))
                .isInstanceOf(IllegalTransactionStateException.class);
        assertThat(coinAccountRepository.findAll()).singleElement()
                .satisfies(account -> assertThat(account.getBalance()).isZero());
    }
}
