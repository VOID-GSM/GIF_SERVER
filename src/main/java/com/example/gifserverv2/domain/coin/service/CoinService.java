package com.example.gifserverv2.domain.coin.service;

import com.example.gifserverv2.domain.coin.entity.CoinAccount;
import com.example.gifserverv2.domain.coin.exception.CoinException;
import com.example.gifserverv2.domain.coin.repository.CoinAccountRepository;
import com.example.gifserverv2.domain.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class CoinService {

    private final CoinAccountRepository coinAccountRepository;
    private final UserRepository userRepository;
    private final CoinAccountOpener coinAccountOpener;

    @Transactional
    public CoinAccount lockAccount(Long userId) {
        return coinAccountRepository.findByUserId(userId).orElseGet(() -> {
            try {
                coinAccountOpener.openIfAbsent(userId);
            } catch (DataIntegrityViolationException e) {
                // 다른 요청이 먼저 만들었다. 그 계좌를 잠가 쓴다
            }
            return coinAccountRepository.findByUserId(userId).orElseThrow();
        });
    }

    @Transactional
    public void earn(Long userId, int amount) {
        if (amount < 0) {
            throw new IllegalArgumentException("지급할 코인은 양수여야 합니다.");
        }
        if (amount == 0) {
            return;
        }
        earn(lockAccount(userId), amount);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    void earn(CoinAccount lockedAccount, int amount) {
        if (amount == 0) {
            return;
        }
        lockedAccount.addCoin(amount);
        syncUserBalance(lockedAccount);
    }

    @Transactional
    public int spend(Long userId, int amount) {
        CoinAccount account = lockAccount(userId);
        if (account.getBalance() < amount) {
            throw CoinException.insufficientBalance();
        }
        account.deductCoin(amount);
        syncUserBalance(account);
        return account.getBalance();
    }

    private void syncUserBalance(CoinAccount account) {
        userRepository.findById(account.getUserId())
                .ifPresent(user -> user.updateCoinBalance(account.getBalance()));
    }
}
