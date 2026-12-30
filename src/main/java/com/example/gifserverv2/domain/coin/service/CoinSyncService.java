package com.example.gifserverv2.domain.coin.service;

import com.example.gifserverv2.domain.coin.entity.CoinAccount;
import com.example.gifserverv2.domain.coin.entity.RewardedCommit;
import com.example.gifserverv2.domain.coin.exception.CoinException;
import com.example.gifserverv2.domain.coin.repository.RewardedCommitRepository;
import com.example.gifserverv2.domain.coin.service.GithubFetchService.PushedCommit;
import com.example.gifserverv2.domain.user.entity.UserEntity;
import com.example.gifserverv2.domain.user.repository.UserRepository;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class CoinSyncService {

    private final GithubFetchService githubFetchService;
    private final CoinService coinService;
    private final RewardedCommitRepository rewardedCommitRepository;
    private final UserRepository userRepository;
    private final PlatformTransactionManager transactionManager;
    private final EntityManager entityManager;

    private static final int COINS_PER_COMMIT = 10;
    // Events API 는 푸시가 몇 분~몇 시간 늦게 보이기도 해서, 마지막 동기화보다 조금 앞부터 다시 본다. 이미 지급한 커밋은 건너뛴다
    private static final Duration EVENT_DELAY_MARGIN = Duration.ofHours(6);

    private record SyncTarget(String githubUsername, String accessToken, Instant since, Instant startedAt) {
    }

    // GitHub 호출은 수백 번까지 늘어나고 느릴 수 있어, 코인 계좌를 잠근 트랜잭션 밖에서 한다
    public int syncCommitCoins(Long userId) {
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        SyncTarget target = transaction.execute(status -> prepare(userId));
        if (target == null) {
            return 0;
        }

        List<PushedCommit> pushed = githubFetchService.fetchPushedCommits(
                target.githubUsername(), target.accessToken(), target.since());

        // REPEATABLE READ 면 계좌 락을 기다리기 전의 스냅샷으로 지급 이력을 읽어, 앞선 동기화가 지급한 커밋을 못 본다 (#495)
        TransactionTemplate rewardTransaction = new TransactionTemplate(transactionManager);
        rewardTransaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        Integer rewardCoins = rewardTransaction.execute(status -> reward(userId, pushed, target.startedAt()));
        return rewardCoins == null ? 0 : rewardCoins;
    }

    private SyncTarget prepare(Long userId) {
        UserEntity user = userRepository.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("사용자를 찾을 수 없습니다."));

        String githubUsername = user.getGithubUsername();
        if (githubUsername == null || githubUsername.isBlank()) {
            throw CoinException.githubNotLinked();
        }

        CoinAccount coinAccount = coinService.lockAccount(userId);

        Instant now = Instant.now();
        Instant connectedAt = user.getGithubConnectedAt();
        if (connectedAt == null) {
            // 연동 시각 백필 전에 연동한 계정이면 지금부터 집계한다
            user.markGithubConnectedAt(now);
            coinAccount.markCommitSynced(now);
            return null;
        }

        return new SyncTarget(githubUsername, user.getGithubAccessToken(),
                syncSince(connectedAt, coinAccount.getLastCommitSyncedAt()), now);
    }

    private int reward(Long userId, List<PushedCommit> pushed, Instant syncedAt) {
        // 요청 하나가 영속성 컨텍스트를 공유(OSIV)해, 비우지 않으면 GitHub 조회 전에 읽은 잔액으로 다른 지급을 덮어쓴다 (#495)
        entityManager.clear();
        // 동시에 동기화하면 같은 커밋을 두 번 지급할 수 있어, 지급 여부 확인부터 계좌를 잠근 채 진행한다
        CoinAccount coinAccount = coinService.lockAccount(userId);
        List<PushedCommit> newCommits = excludeRewarded(userId, pushed);

        rewardedCommitRepository.saveAll(newCommits.stream()
                .map(commit -> new RewardedCommit(userId, commit.sha(), commit.fingerprint(), syncedAt))
                .toList());
        int rewardCoins = newCommits.size() * COINS_PER_COMMIT;
        coinAccount.markCommitSynced(syncedAt);
        coinService.earn(coinAccount, rewardCoins);

        return rewardCoins;
    }

    private static Instant syncSince(Instant connectedAt, Instant lastSyncedAt) {
        if (lastSyncedAt == null) {
            return connectedAt;
        }
        Instant withMargin = lastSyncedAt.minus(EVENT_DELAY_MARGIN);
        return withMargin.isAfter(connectedAt) ? withMargin : connectedAt;
    }

    private List<PushedCommit> excludeRewarded(Long userId, List<PushedCommit> pushed) {
        if (pushed.isEmpty()) {
            return List.of();
        }
        Set<String> seen = new HashSet<>();
        rewardedCommitRepository.findAlreadyRewarded(userId,
                        pushed.stream().map(PushedCommit::sha).toList(),
                        pushed.stream().map(PushedCommit::fingerprint).toList())
                .forEach(rewarded -> {
                    seen.add(rewarded.getSha());
                    seen.add(rewarded.getFingerprint());
                });
        List<PushedCommit> newCommits = new ArrayList<>();
        for (PushedCommit commit : pushed) {
            if (seen.contains(commit.sha()) || seen.contains(commit.fingerprint())) {
                continue;
            }
            seen.add(commit.sha());
            seen.add(commit.fingerprint());
            newCommits.add(commit);
        }
        return newCommits;
    }
}
