package com.example.gifserverv2.domain.coin.service;

import com.example.gifserverv2.domain.coin.repository.CoinAccountRepository;
import com.example.gifserverv2.domain.user.entity.Role;
import com.example.gifserverv2.domain.user.entity.UserEntity;
import com.example.gifserverv2.domain.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect"
})
@Import(CoinService.class)
class CoinServiceTest {

    @Autowired CoinService coinService;
    @Autowired CoinAccountRepository coinAccountRepository;
    @Autowired UserRepository userRepository;

    Long userId;

    @BeforeEach
    void setUp() {
        userId = userRepository.save(new UserEntity("student@gsm.hs.kr", "홍길동", "2101", Role.USER)).getId();
    }

    @Test
    void 영_코인_지급은_코인_계좌를_만들지_않는다() {
        coinService.earn(userId, 0);

        assertThat(coinAccountRepository.findByUserId(userId)).isEmpty();
    }

    @Test
    void 지급하면_계좌_잔액과_프로필_잔액이_함께_늘어난다() {
        coinService.earn(userId, 30);

        assertThat(coinAccountRepository.findByUserId(userId).orElseThrow().getBalance()).isEqualTo(30);
        assertThat(userRepository.findById(userId).orElseThrow().getCoinBalance()).isEqualTo(30);
    }

    @Test
    void 이미_잠근_계좌로_지급해도_계좌_잔액과_프로필_잔액이_함께_늘어난다() {
        coinService.earn(coinService.lockAccount(userId), 20);

        assertThat(coinAccountRepository.findByUserId(userId).orElseThrow().getBalance()).isEqualTo(20);
        assertThat(userRepository.findById(userId).orElseThrow().getCoinBalance()).isEqualTo(20);
    }
}
