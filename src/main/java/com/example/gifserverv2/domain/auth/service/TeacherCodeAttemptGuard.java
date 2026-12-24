package com.example.gifserverv2.domain.auth.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;

/**
 * 선생님 인증번호 시도 횟수를 Redis로 센다. 인증번호를 비교하기 전에 시도를 먼저 예약해 동시 요청으로 한도를 넘지 못하게 하고,
 * 맞으면 예약을 되돌린다. 학교 NAT처럼 여러 선생님이 IP 하나를 쓰는 경우를 위해 IP+이름 단위의 낮은 한도와 IP 단위의 높은 한도를 함께 둔다.
 * Redis 장애 시에는 막지 않는다(fail-open).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class TeacherCodeAttemptGuard {

    static final Duration FAILURE_WINDOW = Duration.ofMinutes(10);
    static final long MAX_FAILURES_PER_IP_AND_NAME = 10;
    static final long MAX_FAILURES_PER_IP = 100;
    private static final String KEY_PREFIX = "teacher-code-fail:";

    // 두 키를 한 번에 INCR(처음이면 EXPIRE)하고, 하나라도 한도를 넘으면 0을 돌려준다.
    private static final DefaultRedisScript<Long> ACQUIRE_SCRIPT = new DefaultRedisScript<>("""
            local ipName = redis.call('INCR', KEYS[1])
            if ipName == 1 then redis.call('EXPIRE', KEYS[1], ARGV[1]) end
            local ip = redis.call('INCR', KEYS[2])
            if ip == 1 then redis.call('EXPIRE', KEYS[2], ARGV[1]) end
            if ipName > tonumber(ARGV[2]) or ip > tonumber(ARGV[3]) then return 0 end
            return 1
            """, Long.class);

    // 만료된 키를 DECR하면 TTL 없는 음수 키가 생기므로 키가 있을 때만 줄인다.
    private static final DefaultRedisScript<Long> RELEASE_SCRIPT = new DefaultRedisScript<>("""
            for i = 1, #KEYS do
              if redis.call('EXISTS', KEYS[i]) == 1 then redis.call('DECR', KEYS[i]) end
            end
            return 1
            """, Long.class);

    private final StringRedisTemplate redis;

    /** 시도 1회를 예약한다. 한도를 넘었으면 false. */
    public boolean tryAcquire(String ip, String normalizedName) {
        try {
            Long allowed = redis.execute(ACQUIRE_SCRIPT, keys(ip, normalizedName),
                    String.valueOf(FAILURE_WINDOW.toSeconds()),
                    String.valueOf(MAX_FAILURES_PER_IP_AND_NAME),
                    String.valueOf(MAX_FAILURES_PER_IP));
            return allowed == null || allowed != 0L;
        } catch (DataAccessException e) {
            log.warn("Teacher code attempt reservation failed, allowing request: {}", e.getMessage());
            return true;
        }
    }

    /** 인증번호가 맞았을 때 예약한 1회를 되돌린다. */
    public void release(String ip, String normalizedName) {
        try {
            redis.execute(RELEASE_SCRIPT, keys(ip, normalizedName));
        } catch (DataAccessException e) {
            log.warn("Teacher code attempt release failed: {}", e.getMessage());
        }
    }

    static List<String> keys(String ip, String normalizedName) {
        String safeIp = ip == null || ip.isBlank() ? "unknown" : ip;
        String nameHash = sha256Hex(normalizedName == null ? "" : normalizedName).substring(0, 32);
        return List.of(KEY_PREFIX + "ip-name:" + safeIp + ":" + nameHash, KEY_PREFIX + "ip:" + safeIp);
    }

    private static String sha256Hex(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
