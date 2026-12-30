package com.example.gifserverv2.domain.coin.service;

import com.example.gifserverv2.domain.coin.entity.CoinAccount;
import com.example.gifserverv2.domain.coin.repository.CoinAccountRepository;
import com.example.gifserverv2.domain.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * H2 에는 MySQL 의 gap lock 이 없어서, 없는 계좌를 잠근 채 다른 트랜잭션이 만들기를 기다리는 문제를 DB 로는 재현할 수 없다.
 * 그래서 계좌가 없을 때 잠그는 조회보다 생성이 먼저 일어나는지를 확인한다. (#492)
 */
@ExtendWith(MockitoExtension.class)
class CoinServiceLockOrderTest {

    @Mock CoinAccountRepository coinAccountRepository;
    @Mock UserRepository userRepository;
    @Mock CoinAccountOpener coinAccountOpener;
    @InjectMocks CoinService coinService;

    @Test
    void 계좌가_없으면_잠그기_전에_만든다() {
        CoinAccount account = CoinAccount.open(1L);
        given(coinAccountRepository.existsByUserId(1L)).willReturn(false);
        given(coinAccountRepository.findByUserId(1L)).willReturn(Optional.of(account));

        assertThat(coinService.lockAccount(1L)).isSameAs(account);

        InOrder order = inOrder(coinAccountRepository, coinAccountOpener);
        order.verify(coinAccountRepository).existsByUserId(1L);
        order.verify(coinAccountOpener).openIfAbsent(1L);
        order.verify(coinAccountRepository).findByUserId(1L);
        verify(coinAccountRepository, times(1)).findByUserId(1L);
    }

    @Test
    void 다른_요청이_먼저_만들었으면_그_계좌를_잠근다() {
        CoinAccount account = CoinAccount.open(1L);
        given(coinAccountRepository.existsByUserId(1L)).willReturn(false);
        willThrow(new DataIntegrityViolationException("duplicate")).given(coinAccountOpener).openIfAbsent(1L);
        given(coinAccountRepository.findByUserId(1L)).willReturn(Optional.of(account));

        assertThat(coinService.lockAccount(1L)).isSameAs(account);
    }

    @Test
    void 계좌가_있으면_만들지_않고_잠근다() {
        CoinAccount account = CoinAccount.open(1L);
        given(coinAccountRepository.existsByUserId(1L)).willReturn(true);
        given(coinAccountRepository.findByUserId(1L)).willReturn(Optional.of(account));

        assertThat(coinService.lockAccount(1L)).isSameAs(account);
        verify(coinAccountOpener, never()).openIfAbsent(1L);
    }
}
