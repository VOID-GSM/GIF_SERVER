package com.example.gifserverv2.domain.auth.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;

/** 선생님 인증번호를 IP별로 몇 번 틀렸는지 Redis로 센다. Redis 장애 시에는 막지 않는다(fail-open). */
@Slf4j
@Component
@RequiredArgsConstructor
public class TeacherCodeAttemptGuard {

    static final Duration FAILURE_WINDOW = Duration.ofMinutes(10);
    static final long MAX_FAILURES_PER_IP = 20;
    private static final String KEY_PREFIX = "teacher-code-fail:";

    // INCR과 EXPIRE를 한 번에 실행해서, 중간에 끊겨 만료 없는 키가 남는 일을 막는다.
    private static final DefaultRedisScript<Long> FAILURE_SCRIPT = new DefaultRedisScript<>("""
            local c = redis.call('INCR', KEYS[1])
            if c == 1 then redis.call('EXPIRE', KEYS[1], ARGV[1]) end
            return c
            """, Long.class);

    private final StringRedisTemplate redis;

    public boolean isBlocked(String ip) {
        try {
            String value = redis.opsForValue().get(key(ip));
            return value != null && Long.parseLong(value) >= MAX_FAILURES_PER_IP;
        } catch (DataAccessException | NumberFormatException e) {
            log.warn("Teacher code attempt lookup failed, allowing request: {}", e.getMessage());
            return false;
        }
    }

    public void recordFailure(String ip) {
        try {
            redis.execute(FAILURE_SCRIPT, List.of(key(ip)), String.valueOf(FAILURE_WINDOW.toSeconds()));
        } catch (DataAccessException e) {
            log.warn("Teacher code failure count update failed: {}", e.getMessage());
        }
    }

    static String key(String ip) {
        return KEY_PREFIX + (ip == null || ip.isBlank() ? "unknown" : ip);
    }
}
