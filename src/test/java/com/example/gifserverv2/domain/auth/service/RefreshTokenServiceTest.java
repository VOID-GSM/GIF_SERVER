package com.example.gifserverv2.domain.auth.service;

import com.example.gifserverv2.domain.auth.entity.RefreshTokenJpaEntity;
import com.example.gifserverv2.domain.auth.entity.RefreshTokenRevokeReason;
import com.example.gifserverv2.domain.auth.exception.AuthErrorCode;
import com.example.gifserverv2.domain.auth.exception.AuthException;
import com.example.gifserverv2.domain.auth.repository.RefreshTokenJpaRepository;
import com.example.gifserverv2.domain.user.entity.ClientRole;
import com.example.gifserverv2.domain.user.entity.Role;
import com.example.gifserverv2.domain.user.entity.UserEntity;
import com.example.gifserverv2.domain.user.repository.UserRepository;
import com.example.gifserverv2.global.security.JwtTokenProvider;
import io.jsonwebtoken.Claims;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 테스트 트랜잭션을 끄고(NOT_SUPPORTED) 서비스 프록시로 호출해, 예외를 던진 뒤의 폐기가 실제로 커밋되는지까지 본다.
 */
@DataJpaTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect"
})
@Import(RefreshTokenServiceTest.Config.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class RefreshTokenServiceTest {

    private static final long REFRESH_MINUTES = 20160;
    private static final long GRACE_SECONDS = 10;
    private static final String SECRET = "test-secret-key-for-refresh-token-service-0123456789";

    @TestConfiguration
    static class Config {

        @Bean
        MutableClock mutableClock() {
            return new MutableClock(Instant.parse("2026-12-24T03:00:00Z"));
        }

        @Bean
        JwtTokenProvider jwtTokenProvider() {
            return new JwtTokenProvider(SECRET, 60);
        }

        @Bean
        @Primary
        RefreshTokenService refreshTokenService(RefreshTokenJpaRepository repository, UserRepository userRepository,
                                                JwtTokenProvider jwtTokenProvider, MutableClock clock) {
            return new RefreshTokenService(repository, userRepository, jwtTokenProvider, REFRESH_MINUTES, 0, clock);
        }

        @Bean
        RefreshTokenService graceRefreshTokenService(RefreshTokenJpaRepository repository, UserRepository userRepository,
                                                     JwtTokenProvider jwtTokenProvider, MutableClock clock) {
            return new RefreshTokenService(repository, userRepository, jwtTokenProvider, REFRESH_MINUTES, GRACE_SECONDS, clock);
        }
    }

    @Autowired RefreshTokenService refreshTokenService;
    @Autowired @Qualifier("graceRefreshTokenService") RefreshTokenService graceRefreshTokenService;
    @Autowired RefreshTokenJpaRepository refreshTokenRepository;
    @Autowired UserRepository userRepository;
    @Autowired JwtTokenProvider jwtTokenProvider;
    @Autowired MutableClock clock;
    @Autowired PlatformTransactionManager transactionManager;

    Long userId;
    Long otherUserId;

    @BeforeEach
    void setUp() {
        clock.set(Instant.parse("2026-12-24T03:00:00Z"));
        userId = userRepository.save(new UserEntity("s1203@gsm.hs.kr", "김학생", "1203", Role.USER, "1")).getId();
        otherUserId = userRepository.save(new UserEntity("s1204@gsm.hs.kr", "이학생", "1204", Role.USER, "1")).getId();
    }

    @AfterEach
    void tearDown() {
        refreshTokenRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    void 발급하면_원문은_저장하지_않고_해시만_14일_만료로_저장한다() {
        IssuedRefreshToken issued = refreshTokenService.issue(userId, null);

        assertThat(issued.value()).hasSize(43);
        assertThat(issued.maxAgeSeconds()).isEqualTo(1_209_600L);
        List<RefreshTokenJpaEntity> rows = refreshTokenRepository.findAll();
        assertThat(rows).hasSize(1);
        RefreshTokenJpaEntity row = rows.get(0);
        assertThat(row.getTokenHash()).hasSize(64).isEqualTo(RefreshTokenService.hash(issued.value()))
                .isNotEqualTo(issued.value());
        assertThat(row.getUserId()).isEqualTo(userId);
        assertThat(row.getExpiresAt()).isEqualTo(now().plusDays(14));
        assertThat(row.getRevokedAt()).isNull();
    }

    @Test
    void 발급할_때_그_사용자의_만료된_행만_정리한다() {
        refreshTokenRepository.save(RefreshTokenJpaEntity.issue(userId, "a".repeat(64), now().minusSeconds(1), now().minusDays(15)));
        refreshTokenRepository.save(RefreshTokenJpaEntity.issue(otherUserId, "b".repeat(64), now().minusSeconds(1), now().minusDays(15)));

        refreshTokenService.issue(userId, null);

        assertThat(refreshTokenRepository.findAll())
                .extracting(RefreshTokenJpaEntity::getTokenHash)
                .contains("b".repeat(64))
                .doesNotContain("a".repeat(64))
                .hasSize(2);
    }

    @Test
    void 로그인에_실려온_이전_쿠키_토큰은_같은_사용자_것이면_LOGOUT으로_폐기한다() {
        String previous = refreshTokenService.issue(userId, null).value();

        refreshTokenService.issue(userId, previous);

        assertThat(row(previous).getRevokeReason()).isEqualTo(RefreshTokenRevokeReason.LOGOUT);
        assertThat(activeCount(userId)).isEqualTo(1);
    }

    @Test
    void 로그인에_실려온_이전_쿠키가_다른_사용자_것이거나_위조면_무시한다() {
        String othersToken = refreshTokenService.issue(otherUserId, null).value();

        assertThatCode(() -> refreshTokenService.issue(userId, othersToken)).doesNotThrowAnyException();
        assertThatCode(() -> refreshTokenService.issue(userId, "forged")).doesNotThrowAnyException();

        assertThat(row(othersToken).getRevokedAt()).isNull();
    }

    @Test
    void 재발급하면_새_토큰으로_바꾸고_만료는_늘리지_않으며_최신_사용자_정보로_accessToken을_만든다() {
        String old = refreshTokenService.issue(userId, null).value();
        LocalDateTime originalExpiry = row(old).getExpiresAt();
        UserEntity user = userRepository.findById(userId).orElseThrow();
        user.updateClientAdditionalInfo(ClientRole.LEADER);
        userRepository.save(user);
        clock.advance(Duration.ofHours(1));

        ReissueResult result = refreshTokenService.reissue(old);

        assertThat(result.refreshToken()).isNotNull();
        assertThat(result.refreshToken().value()).isNotEqualTo(old).hasSize(43);
        assertThat(result.refreshToken().maxAgeSeconds()).isEqualTo(1_209_600L - 3600);
        RefreshTokenJpaEntity oldRow = row(old);
        RefreshTokenJpaEntity newRow = row(result.refreshToken().value());
        assertThat(oldRow.getRevokeReason()).isEqualTo(RefreshTokenRevokeReason.ROTATED);
        assertThat(oldRow.getReplacedById()).isEqualTo(newRow.getId());
        assertThat(newRow.getExpiresAt()).isEqualTo(originalExpiry);
        assertThat(newRow.getRevokedAt()).isNull();

        assertThat(result.response().accessTokenExpiresIn()).isEqualTo(3600L);
        Claims claims = jwtTokenProvider.parseClaims(result.response().accessToken());
        assertThat(claims.getSubject()).isEqualTo(userId.toString());
        assertThat(claims.get("role", String.class)).isEqualTo(Role.USER.name());
        assertThat(claims.get("clientRole", String.class)).isEqualTo(ClientRole.LEADER.name());
    }

    @Test
    void 쿠키가_없거나_비어_있으면_MISSING() {
        assertAuthError(() -> refreshTokenService.reissue(null), AuthErrorCode.REFRESH_TOKEN_MISSING);
        assertAuthError(() -> refreshTokenService.reissue(""), AuthErrorCode.REFRESH_TOKEN_MISSING);
        assertAuthError(() -> refreshTokenService.reissue("  "), AuthErrorCode.REFRESH_TOKEN_MISSING);
    }

    @Test
    void DB에_없는_값이면_INVALID() {
        refreshTokenService.issue(userId, null);

        assertAuthError(() -> refreshTokenService.reissue("forged-token"), AuthErrorCode.REFRESH_TOKEN_INVALID);
        assertThat(activeCount(userId)).isEqualTo(1);
    }

    @Test
    void 만료된_토큰이면_EXPIRED() {
        String raw = refreshTokenService.issue(userId, null).value();
        clock.advance(Duration.ofDays(14));

        assertAuthError(() -> refreshTokenService.reissue(raw), AuthErrorCode.REFRESH_TOKEN_EXPIRED);
    }

    @Test
    void 로그아웃으로_폐기된_토큰이면_INVALID이고_다른_기기는_유지한다() {
        String loggedOut = refreshTokenService.issue(userId, null).value();
        refreshTokenService.issue(userId, null);
        refreshTokenService.revoke(loggedOut);

        assertAuthError(() -> refreshTokenService.reissue(loggedOut), AuthErrorCode.REFRESH_TOKEN_INVALID);
        assertThat(activeCount(userId)).isEqualTo(1);
    }

    @Test
    void 사용자가_없으면_USER_NOT_FOUND이고_토큰_폐기가_커밋된다() {
        Long ghostId = userRepository.save(new UserEntity("ghost@gsm.hs.kr", "유령", "1299", Role.USER, "1")).getId();
        String raw = refreshTokenService.issue(ghostId, null).value();
        userRepository.deleteById(ghostId);

        assertAuthError(() -> refreshTokenService.reissue(raw), AuthErrorCode.USER_NOT_FOUND);

        assertThat(row(raw).getRevokeReason()).isEqualTo(RefreshTokenRevokeReason.LOGOUT);
    }

    @Test
    void 유예가_0이면_rotation된_토큰을_다시_내면_REUSED이고_그_사용자의_활성_토큰이_전부_폐기된다() {
        String first = refreshTokenService.issue(userId, null).value();
        String otherDevice = refreshTokenService.issue(userId, null).value();
        String othersToken = refreshTokenService.issue(otherUserId, null).value();
        String rotated = refreshTokenService.reissue(first).refreshToken().value();

        assertAuthError(() -> refreshTokenService.reissue(first), AuthErrorCode.REFRESH_TOKEN_REUSED);

        assertThat(activeCount(userId)).isZero();
        assertThat(row(rotated).getRevokeReason()).isEqualTo(RefreshTokenRevokeReason.REUSE_DETECTED);
        assertThat(row(otherDevice).getRevokeReason()).isEqualTo(RefreshTokenRevokeReason.REUSE_DETECTED);
        assertThat(row(first).getRevokeReason()).isEqualTo(RefreshTokenRevokeReason.ROTATED);
        assertThat(row(othersToken).getRevokedAt()).isNull();
    }

    @Test
    void 재사용_탐지로_폐기된_토큰을_다시_내면_INVALID이고_새로_로그인한_토큰은_유지한다() {
        String first = refreshTokenService.issue(userId, null).value();
        String rotated = refreshTokenService.reissue(first).refreshToken().value();
        assertAuthError(() -> refreshTokenService.reissue(first), AuthErrorCode.REFRESH_TOKEN_REUSED);
        String relogin = refreshTokenService.issue(userId, null).value();

        assertAuthError(() -> refreshTokenService.reissue(rotated), AuthErrorCode.REFRESH_TOKEN_INVALID);

        assertThat(row(relogin).getRevokedAt()).isNull();
    }

    @Test
    void 유예_안에_이전_토큰을_다시_내면_후속_토큰을_rotation해_새_쿠키를_주고_그_쿠키로_다음_재발급이_된다() {
        String first = graceRefreshTokenService.issue(userId, null).value();
        LocalDateTime originalExpiry = row(first).getExpiresAt();
        String lost = graceRefreshTokenService.reissue(first).refreshToken().value();
        clock.advance(Duration.ofSeconds(GRACE_SECONDS));

        ReissueResult again = graceRefreshTokenService.reissue(first);

        assertThat(again.refreshToken()).isNotNull();
        String retried = again.refreshToken().value();
        assertThat(retried).isNotEqualTo(first).isNotEqualTo(lost);
        assertThat(again.refreshToken().maxAgeSeconds()).isEqualTo(1_209_600L - GRACE_SECONDS);
        assertThat(jwtTokenProvider.parseClaims(again.response().accessToken()).getSubject()).isEqualTo(userId.toString());
        RefreshTokenJpaEntity lostRow = row(lost);
        RefreshTokenJpaEntity retriedRow = row(retried);
        assertThat(lostRow.getRevokeReason()).isEqualTo(RefreshTokenRevokeReason.ROTATED);
        assertThat(lostRow.getReplacedById()).isEqualTo(retriedRow.getId());
        assertThat(retriedRow.getExpiresAt()).isEqualTo(originalExpiry);
        assertThat(activeCount(userId)).isEqualTo(1);

        clock.advance(Duration.ofHours(1));
        ReissueResult next = graceRefreshTokenService.reissue(retried);

        assertThat(next.refreshToken()).isNotNull();
        assertThat(row(retried).getRevokeReason()).isEqualTo(RefreshTokenRevokeReason.ROTATED);
        assertThat(activeCount(userId)).isEqualTo(1);
    }

    @Test
    void 유예_안에_이전_토큰을_두_번_다시_내도_체인의_활성_토큰을_rotation해_새_쿠키를_준다() {
        String first = graceRefreshTokenService.issue(userId, null).value();
        graceRefreshTokenService.reissue(first);
        graceRefreshTokenService.reissue(first);
        clock.advance(Duration.ofSeconds(GRACE_SECONDS));

        ReissueResult third = graceRefreshTokenService.reissue(first);

        assertThat(third.refreshToken()).isNotNull();
        assertThat(row(third.refreshToken().value()).getRevokedAt()).isNull();
        assertThat(activeCount(userId)).isEqualTo(1);
    }

    @Test
    void 유예를_켜도_유예_시간이_지나면_REUSED() {
        String first = graceRefreshTokenService.issue(userId, null).value();
        graceRefreshTokenService.reissue(first);
        clock.advance(Duration.ofSeconds(GRACE_SECONDS + 1));

        assertAuthError(() -> graceRefreshTokenService.reissue(first), AuthErrorCode.REFRESH_TOKEN_REUSED);
        assertThat(activeCount(userId)).isZero();
    }

    @Test
    void 유예를_켜도_후속_토큰이_폐기됐으면_REUSED() {
        String first = graceRefreshTokenService.issue(userId, null).value();
        String rotated = graceRefreshTokenService.reissue(first).refreshToken().value();
        graceRefreshTokenService.revoke(rotated);

        assertAuthError(() -> graceRefreshTokenService.reissue(first), AuthErrorCode.REFRESH_TOKEN_REUSED);
    }

    @Test
    void 로그아웃하면_그_토큰만_LOGOUT으로_폐기한다() {
        String raw = refreshTokenService.issue(userId, null).value();
        String otherDevice = refreshTokenService.issue(userId, null).value();

        refreshTokenService.revoke(raw);

        assertThat(row(raw).getRevokeReason()).isEqualTo(RefreshTokenRevokeReason.LOGOUT);
        assertThat(row(otherDevice).getRevokedAt()).isNull();
    }

    @Test
    void 로그아웃은_없는_쿠키_위조_중복_호출에도_예외가_없다() {
        String raw = refreshTokenService.issue(userId, null).value();

        assertThatCode(() -> {
            refreshTokenService.revoke(null);
            refreshTokenService.revoke("");
            refreshTokenService.revoke("forged");
            refreshTokenService.revoke(raw);
            refreshTokenService.revoke(raw);
        }).doesNotThrowAnyException();

        assertThat(row(raw).getRevokeReason()).isEqualTo(RefreshTokenRevokeReason.LOGOUT);
    }

    @Test
    void rotation된_토큰으로_로그아웃하면_체인의_활성_후속_토큰을_폐기한다() {
        String first = refreshTokenService.issue(userId, null).value();
        String second = refreshTokenService.reissue(first).refreshToken().value();
        String third = refreshTokenService.reissue(second).refreshToken().value();

        refreshTokenService.revoke(first);

        assertThat(row(third).getRevokeReason()).isEqualTo(RefreshTokenRevokeReason.LOGOUT);
        assertThat(row(second).getRevokeReason()).isEqualTo(RefreshTokenRevokeReason.ROTATED);
        assertThat(activeCount(userId)).isZero();
    }

    @Test
    void 이전_쿠키_로그아웃이_체인_중간_토큰의_재발급과_겹쳐도_로그아웃_뒤_활성_토큰이_남지_않는다() throws Exception {
        String first = refreshTokenService.issue(userId, null).value();
        String second = refreshTokenService.reissue(first).refreshToken().value();
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        CountDownLatch rotated = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);

        String next;
        try {
            Future<String> reissue = executor.submit(() -> transaction.execute(status -> {
                String rotatedRaw = refreshTokenService.reissue(second).refreshToken().value();
                rotated.countDown();
                sleepQuietly(Duration.ofMillis(500));
                return rotatedRaw;
            }));
            assertThat(rotated.await(5, TimeUnit.SECONDS)).isTrue();
            Future<?> logout = executor.submit(() -> refreshTokenService.revoke(first));
            next = reissue.get(10, TimeUnit.SECONDS);
            logout.get(10, TimeUnit.SECONDS);
        } finally {
            executor.shutdown();
        }

        assertThat(row(second).getRevokeReason()).isEqualTo(RefreshTokenRevokeReason.ROTATED);
        assertThat(row(second).getReplacedById()).isEqualTo(row(next).getId());
        assertThat(row(next).getRevokeReason()).isEqualTo(RefreshTokenRevokeReason.LOGOUT);
        assertThat(activeCount(userId)).isZero();
    }

    @Test
    void 같은_토큰으로_동시에_재발급하면_하나만_성공하고_나머지는_REUSED로_전부_폐기된다() throws Exception {
        String raw = refreshTokenService.issue(userId, null).value();
        int threads = 2;
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Object>> futures = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            Callable<Object> task = () -> {
                ready.countDown();
                start.await();
                try {
                    return refreshTokenService.reissue(raw);
                } catch (Exception e) {
                    return e;
                }
            };
            futures.add(executor.submit(task));
        }
        ready.await();
        start.countDown();
        List<Object> results = new ArrayList<>();
        for (Future<Object> future : futures) {
            results.add(future.get(10, TimeUnit.SECONDS));
        }
        executor.shutdown();

        assertThat(results).filteredOn(ReissueResult.class::isInstance).hasSize(1);
        assertThat(results).filteredOn(r -> r instanceof AuthException e
                && e.getErrorCode() == AuthErrorCode.REFRESH_TOKEN_REUSED).hasSize(1);
        assertThat(activeCount(userId)).isZero();
    }

    @Test
    void 만료_설정이_0_이하이면_기동에_실패한다() {
        assertThatThrownBy(() -> new RefreshTokenService(refreshTokenRepository, userRepository, jwtTokenProvider, 0, 0, clock))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new RefreshTokenService(refreshTokenRepository, userRepository, jwtTokenProvider, 10, -1, clock))
                .isInstanceOf(IllegalStateException.class);
    }

    private void assertAuthError(Runnable call, AuthErrorCode code) {
        assertThatThrownBy(call::run)
                .isInstanceOfSatisfying(AuthException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(code);
                    assertThat(e.getCode()).isEqualTo(code.name());
                    assertThat(e.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
                });
    }

    private static void sleepQuietly(Duration duration) {
        try {
            Thread.sleep(duration.toMillis());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private RefreshTokenJpaEntity row(String raw) {
        String hash = RefreshTokenService.hash(raw);
        return refreshTokenRepository.findAll().stream()
                .filter(t -> t.getTokenHash().equals(hash))
                .findFirst()
                .orElseThrow();
    }

    private long activeCount(Long ownerId) {
        LocalDateTime now = now();
        return refreshTokenRepository.findAll().stream()
                .filter(t -> t.getUserId().equals(ownerId) && t.isActive(now))
                .count();
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock);
    }

    static class MutableClock extends Clock {

        private volatile Instant instant;

        MutableClock(Instant instant) {
            this.instant = instant;
        }

        void set(Instant instant) {
            this.instant = instant;
        }

        void advance(Duration duration) {
            this.instant = instant.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneId.of("Asia/Seoul");
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return instant;
        }
    }
}
