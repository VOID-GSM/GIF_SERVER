package com.example.gifserverv2.domain.assessment.catchase.service;

import com.example.gifserverv2.domain.assessment.catchase.entity.CatChaseRound;
import com.example.gifserverv2.domain.assessment.catchase.repository.CatChaseJudgmentRepository;
import com.example.gifserverv2.domain.assessment.catchase.repository.CatChaseQuestionRepository;
import com.example.gifserverv2.domain.assessment.catchase.repository.CatChaseRoundRepository;
import com.example.gifserverv2.domain.assessment.common.dto.StartAssessmentRoundRequest;
import com.example.gifserverv2.domain.assessment.ranking.service.AssessmentRankingCalculator;
import com.example.gifserverv2.domain.coin.service.CoinAccountOpener;
import com.example.gifserverv2.domain.coin.service.CoinService;
import com.example.gifserverv2.domain.user.entity.Role;
import com.example.gifserverv2.domain.user.entity.UserEntity;
import com.example.gifserverv2.domain.user.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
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

/**
 * 같은 사용자가 시작 버튼을 동시에 눌러도 진행 중 라운드가 하나만 생기는지 확인한다 (#397).
 */
@DataJpaTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect"
})
@Import({CatChaseService.class, CoinService.class, CoinAccountOpener.class, AssessmentRankingCalculator.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class CatChaseStartConcurrencyTest {

    @Autowired CatChaseService service;
    @Autowired UserRepository userRepository;
    @Autowired CatChaseRoundRepository roundRepository;
    @Autowired CatChaseQuestionRepository questionRepository;
    @Autowired CatChaseJudgmentRepository judgmentRepository;

    Long userId;

    @BeforeEach
    void setUp() {
        userId = userRepository.save(new UserEntity("a@gsm.hs.kr", "홍길동", "1101", Role.USER, "1")).getId();
    }

    @AfterEach
    void tearDown() {
        judgmentRepository.deleteAll();
        questionRepository.deleteAll();
        roundRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    void 같은_사용자가_동시에_시작해도_진행_중_라운드는_하나다() throws Exception {
        int threads = 5;
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        List<Future<Long>> results = new ArrayList<>();
        try {
            for (int i = 0; i < threads; i++) {
                results.add(executor.submit(() -> {
                    start.await();
                    return service.startRound(userId, new StartAssessmentRoundRequest(5)).roundId();
                }));
            }
            start.countDown();
            for (Future<Long> result : results) {
                result.get(30, TimeUnit.SECONDS);
            }
        } finally {
            executor.shutdownNow();
        }

        List<CatChaseRound> inProgress = roundRepository.findAll().stream()
                .filter(CatChaseRound::isInProgress)
                .toList();
        assertThat(inProgress).hasSize(1);
        assertThat(results).allSatisfy(result -> assertThat(result.get()).isEqualTo(inProgress.get(0).getId()));
    }
}
