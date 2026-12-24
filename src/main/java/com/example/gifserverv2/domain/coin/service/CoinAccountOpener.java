package com.example.gifserverv2.domain.coin.service;

import com.example.gifserverv2.domain.coin.entity.CoinAccount;
import com.example.gifserverv2.domain.coin.repository.CoinAccountRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class CoinAccountOpener {

    private final CoinAccountRepository coinAccountRepository;

    // 별도 트랜잭션에서 만들어, 동시에 만들다 user_id UNIQUE 에 걸려도 호출한 트랜잭션은 이어갈 수 있게 한다
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void openIfAbsent(Long userId) {
        if (coinAccountRepository.existsByUserId(userId)) {
            return;
        }
        coinAccountRepository.saveAndFlush(CoinAccount.open(userId));
    }
}
