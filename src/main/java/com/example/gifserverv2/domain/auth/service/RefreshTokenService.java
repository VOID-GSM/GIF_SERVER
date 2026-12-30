package com.example.gifserverv2.domain.auth.service;

import com.example.gifserverv2.domain.auth.dto.response.CreateAccessTokenResponse;
import com.example.gifserverv2.domain.auth.entity.RefreshTokenJpaEntity;
import com.example.gifserverv2.domain.auth.entity.RefreshTokenRevokeReason;
import com.example.gifserverv2.domain.auth.exception.AuthException;
import com.example.gifserverv2.domain.auth.repository.RefreshTokenJpaRepository;
import com.example.gifserverv2.domain.user.entity.UserEntity;
import com.example.gifserverv2.domain.user.repository.UserRepository;
import com.example.gifserverv2.global.security.JwtTokenProvider;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;

@Slf4j
@Service
public class RefreshTokenService {

    private static final int TOKEN_BYTES = 32;
    private static final int MAX_SUCCESSOR_CHAIN = 10;

    private final SecureRandom secureRandom = new SecureRandom();
    private final RefreshTokenJpaRepository refreshTokenRepository;
    private final UserRepository userRepository;
    private final JwtTokenProvider jwtTokenProvider;
    private final long refreshExpirationMinutes;
    private final long reuseGraceSeconds;
    private final Clock clock;

    @Autowired
    public RefreshTokenService(RefreshTokenJpaRepository refreshTokenRepository,
                               UserRepository userRepository,
                               JwtTokenProvider jwtTokenProvider,
                               @Value("${jwt.refresh-expiration:20160}") long refreshExpirationMinutes,
                               @Value("${jwt.refresh-reuse-grace-seconds:0}") long reuseGraceSeconds) {
        this(refreshTokenRepository, userRepository, jwtTokenProvider, refreshExpirationMinutes, reuseGraceSeconds,
                Clock.systemDefaultZone());
    }

    RefreshTokenService(RefreshTokenJpaRepository refreshTokenRepository,
                        UserRepository userRepository,
                        JwtTokenProvider jwtTokenProvider,
                        long refreshExpirationMinutes,
                        long reuseGraceSeconds,
                        Clock clock) {
        if (refreshExpirationMinutes <= 0) {
            throw new IllegalStateException("jwt.refresh-expiration must be positive: " + refreshExpirationMinutes);
        }
        if (reuseGraceSeconds < 0) {
            throw new IllegalStateException("jwt.refresh-reuse-grace-seconds must not be negative: " + reuseGraceSeconds);
        }
        this.refreshTokenRepository = refreshTokenRepository;
        this.userRepository = userRepository;
        this.jwtTokenProvider = jwtTokenProvider;
        this.refreshExpirationMinutes = refreshExpirationMinutes;
        this.reuseGraceSeconds = reuseGraceSeconds;
        this.clock = clock;
    }

    /**
     * 로그인 트랜잭션에 합류해 새 refresh token 을 만든다. 이 브라우저에 남아 있던 같은 사용자의 토큰은 폐기한다.
     */
    @Transactional
    public IssuedRefreshToken issue(Long userId, String previousRawToken) {
        LocalDateTime now = LocalDateTime.now(clock);
        revokePreviousOfSameUser(userId, previousRawToken, now);
        refreshTokenRepository.deleteByUserIdAndExpiresAtBefore(userId, now);

        String raw = generateRawToken();
        LocalDateTime expiresAt = now.plusMinutes(refreshExpirationMinutes);
        refreshTokenRepository.save(RefreshTokenJpaEntity.issue(userId, hash(raw), expiresAt, now));
        return new IssuedRefreshToken(raw, refreshExpirationMinutes * 60);
    }

    // 재사용 탐지·사용자 없음은 토큰을 폐기한 뒤 예외를 던진다. 롤백되면 폐기가 사라지므로 커밋한다.
    @Transactional(noRollbackFor = AuthException.class)
    public ReissueResult reissue(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            throw AuthException.refreshTokenMissing();
        }
        RefreshTokenJpaEntity token = refreshTokenRepository.findByTokenHashForUpdate(hash(rawToken))
                .orElseThrow(AuthException::refreshTokenInvalid);
        LocalDateTime now = LocalDateTime.now(clock);

        RefreshTokenJpaEntity graceSuccessor = null;
        if (token.isRevoked()) {
            if (token.getRevokeReason() != RefreshTokenRevokeReason.ROTATED) {
                throw AuthException.refreshTokenInvalid();
            }
            graceSuccessor = findGraceSuccessor(token, now).orElse(null);
            if (graceSuccessor == null) {
                int revoked = refreshTokenRepository.revokeAllActiveByUserId(
                        token.getUserId(), now, RefreshTokenRevokeReason.REUSE_DETECTED);
                log.warn("Refresh token reuse detected: userId={}, tokenId={}, revokedCount={}",
                        token.getUserId(), token.getId(), revoked);
                throw AuthException.refreshTokenReused();
            }
        }

        if (token.isExpired(now)) {
            throw AuthException.refreshTokenExpired();
        }

        Optional<UserEntity> user = userRepository.findById(token.getUserId());
        if (user.isEmpty()) {
            token.revoke(now, RefreshTokenRevokeReason.LOGOUT);
            if (graceSuccessor != null) {
                graceSuccessor.revoke(now, RefreshTokenRevokeReason.LOGOUT);
            }
            throw AuthException.userNotFound();
        }

        CreateAccessTokenResponse response = new CreateAccessTokenResponse(
                jwtTokenProvider.createToken(user.get()), jwtTokenProvider.getAccessTokenValiditySeconds());

        // 유예 재제출은 이전 응답을 받지 못한 경우일 수 있으므로 후속 토큰을 다시 rotation 해 쿠키를 최신으로 돌린다
        RefreshTokenJpaEntity current = (graceSuccessor != null) ? graceSuccessor : token;
        String newRaw = generateRawToken();
        RefreshTokenJpaEntity next = refreshTokenRepository.save(
                RefreshTokenJpaEntity.issue(current.getUserId(), hash(newRaw), current.getExpiresAt(), now));
        current.rotate(now, next.getId());
        return new ReissueResult(response,
                new IssuedRefreshToken(newRaw, Duration.between(now, current.getExpiresAt()).getSeconds()));
    }

    /**
     * 이 사용자의 살아 있는 refresh token 을 모두 폐기한다. 영속성 컨텍스트를 비우므로 엔티티 변경을 끝낸 뒤 부른다.
     */
    @Transactional
    public int revokeAll(Long userId, RefreshTokenRevokeReason reason) {
        return refreshTokenRepository.revokeAllActiveByUserId(userId, LocalDateTime.now(clock), reason);
    }

    /**
     * 이 기기의 refresh token 을 폐기한다. 없거나 이미 폐기된 토큰이면 아무것도 하지 않는다.
     */
    @Transactional
    public void revoke(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return;
        }
        Optional<RefreshTokenJpaEntity> found = refreshTokenRepository.findByTokenHashForUpdate(hash(rawToken));
        if (found.isEmpty()) {
            return;
        }
        RefreshTokenJpaEntity token = found.get();
        LocalDateTime now = LocalDateTime.now(clock);
        if (!token.isRevoked()) {
            token.revoke(now, RefreshTokenRevokeReason.LOGOUT);
            return;
        }
        // 로그아웃과 동시에 끝난 재발급의 후속 토큰이 쿠키를 되살리지 못하게 rotation 체인을 따라 폐기한다.
        // 재발급이 rotation 중인 후속 토큰을 옛 값으로 덮어쓰지 않도록 잠그고 읽는다 (#430)
        RefreshTokenJpaEntity current = token;
        for (int i = 0; i < MAX_SUCCESSOR_CHAIN
                && current.getRevokeReason() == RefreshTokenRevokeReason.ROTATED
                && current.getReplacedById() != null; i++) {
            Optional<RefreshTokenJpaEntity> successor = refreshTokenRepository.findByIdForUpdate(current.getReplacedById());
            if (successor.isEmpty()) {
                return;
            }
            if (!successor.get().isRevoked()) {
                successor.get().revoke(now, RefreshTokenRevokeReason.LOGOUT);
                return;
            }
            current = successor.get();
        }
    }

    // 유예는 graceSeconds > 0 일 때만 본다. 0 이면 같은 시각에 들어온 재제출도 재사용으로 처리한다.
    // 유예 재제출이 다시 rotation 하므로 체인을 따라가 활성인 마지막 토큰을 찾는다. 유예 기준은 처음 낸 토큰의 교체 시각이다
    private Optional<RefreshTokenJpaEntity> findGraceSuccessor(RefreshTokenJpaEntity token, LocalDateTime now) {
        if (reuseGraceSeconds <= 0 || token.getReplacedById() == null) {
            return Optional.empty();
        }
        if (now.isAfter(token.getRevokedAt().plusSeconds(reuseGraceSeconds))) {
            return Optional.empty();
        }
        RefreshTokenJpaEntity current = token;
        for (int i = 0; i < MAX_SUCCESSOR_CHAIN
                && current.getRevokeReason() == RefreshTokenRevokeReason.ROTATED
                && current.getReplacedById() != null; i++) {
            Optional<RefreshTokenJpaEntity> successor = refreshTokenRepository.findByIdForUpdate(current.getReplacedById());
            if (successor.isEmpty()) {
                return Optional.empty();
            }
            if (successor.get().isActive(now)) {
                return successor;
            }
            current = successor.get();
        }
        return Optional.empty();
    }

    private void revokePreviousOfSameUser(Long userId, String previousRawToken, LocalDateTime now) {
        if (previousRawToken == null || previousRawToken.isBlank()) {
            return;
        }
        refreshTokenRepository.findByTokenHashForUpdate(hash(previousRawToken))
                .filter(previous -> previous.getUserId().equals(userId))
                .ifPresent(previous -> previous.revoke(now, RefreshTokenRevokeReason.LOGOUT));
    }

    private String generateRawToken() {
        byte[] bytes = new byte[TOKEN_BYTES];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    static String hash(String raw) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(raw.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }
}
