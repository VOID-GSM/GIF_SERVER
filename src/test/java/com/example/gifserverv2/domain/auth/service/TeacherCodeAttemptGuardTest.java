package com.example.gifserverv2.domain.auth.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.when;

/**
 * Redis 서버 없이 Lua 스크립트와 같은 규칙(INCR 후 한도 비교, 키가 있을 때만 DECR)으로 동작하는 가짜 Redis로 검사한다.
 * Lua 스크립트 자체를 실제 Redis에서 실행하는 검증은 아니다.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class TeacherCodeAttemptGuardTest {

    private static final String IP = "1.2.3.4";

    @Mock
    private StringRedisTemplate redis;

    private final Map<String, Long> store = new HashMap<>();
    private final Map<String, String> ttl = new HashMap<>();
    private TeacherCodeAttemptGuard guard;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        when(redis.execute(any(RedisScript.class), anyList(), any(Object[].class))).thenAnswer(invocation -> {
            RedisScript<Long> script = invocation.getArgument(0);
            List<String> keys = invocation.getArgument(1);
            Object[] args = invocation.getRawArguments().length > 2
                    ? java.util.Arrays.copyOfRange(invocation.getRawArguments(), 2, invocation.getRawArguments().length)
                    : new Object[0];
            if (args.length == 1 && args[0] instanceof Object[] varargs) {
                args = varargs;
            }
            String source = script.getScriptAsString();
            if (source.contains("INCR")) {
                return acquire(keys, args);
            }
            return release(keys);
        });
        guard = new TeacherCodeAttemptGuard(redis);
    }

    private Long acquire(List<String> keys, Object[] args) {
        long ipName = incr(keys.get(0), (String) args[0]);
        long ip = incr(keys.get(1), (String) args[0]);
        return ipName > Long.parseLong((String) args[1]) || ip > Long.parseLong((String) args[2]) ? 0L : 1L;
    }

    private long incr(String key, String ttlSeconds) {
        long value = store.merge(key, 1L, Long::sum);
        if (value == 1L) {
            ttl.put(key, ttlSeconds);
        }
        return value;
    }

    private Long release(List<String> keys) {
        for (String key : keys) {
            if (store.containsKey(key)) {
                store.merge(key, -1L, Long::sum);
            }
        }
        return 1L;
    }

    @Test
    void IP_이름_한도_10회까지는_통과하고_11번째는_false() {
        for (int i = 0; i < 10; i++) {
            assertThat(guard.tryAcquire(IP, "김선생")).isTrue();
        }
        assertThat(guard.tryAcquire(IP, "김선생")).isFalse();
    }

    @Test
    void IP_이름_한도에_걸려도_같은_IP의_다른_이름은_통과한다() {
        for (int i = 0; i < 11; i++) {
            guard.tryAcquire(IP, "김선생");
        }
        assertThat(guard.tryAcquire(IP, "김선생")).isFalse();

        assertThat(guard.tryAcquire(IP, "이선생")).isTrue();
        assertThat(guard.tryAcquire("5.6.7.8", "김선생")).isTrue();
    }

    @Test
    void IP_한도_100회를_넘으면_새_이름도_false() {
        for (int i = 0; i < 100; i++) {
            assertThat(guard.tryAcquire(IP, "선생" + (i % 20))).isTrue();
        }
        assertThat(guard.tryAcquire(IP, "처음보는이름")).isFalse();
    }

    @Test
    void 키는_IP_이름_해시와_IP로_나뉘고_TTL은_600초다() {
        List<String> keys = TeacherCodeAttemptGuard.keys(IP, "김선생");

        assertThat(keys).hasSize(2);
        assertThat(keys.get(0)).startsWith("teacher-code-fail:ip-name:1.2.3.4:").doesNotContain("김선생");
        assertThat(keys.get(1)).isEqualTo("teacher-code-fail:ip:1.2.3.4");
        assertThat(TeacherCodeAttemptGuard.keys(IP, "김선생").get(0))
                .isNotEqualTo(TeacherCodeAttemptGuard.keys(IP, "이선생").get(0));

        guard.tryAcquire(IP, "김선생");
        assertThat(ttl).containsEntry(keys.get(0), "600").containsEntry(keys.get(1), "600");
    }

    @Test
    void IP가_없으면_unknown_키를_쓴다() {
        assertThat(TeacherCodeAttemptGuard.keys(null, "김선생").get(1)).isEqualTo("teacher-code-fail:ip:unknown");
        assertThat(TeacherCodeAttemptGuard.keys("", "김선생").get(1)).isEqualTo("teacher-code-fail:ip:unknown");
    }

    @Test
    void release는_예약한_1회를_되돌려_성공한_시도가_한도를_쓰지_않는다() {
        for (int i = 0; i < 20; i++) {
            assertThat(guard.tryAcquire(IP, "김선생")).isTrue();
            guard.release(IP, "김선생");
        }
        List<String> keys = TeacherCodeAttemptGuard.keys(IP, "김선생");
        assertThat(store.get(keys.get(0))).isZero();
        assertThat(store.get(keys.get(1))).isZero();
    }

    @Test
    void release는_키가_없으면_DECR하지_않아_음수_키를_만들지_않는다() {
        guard.release(IP, "김선생");

        assertThat(store).isEmpty();
    }

    @Test
    void release_스크립트는_EXISTS로_확인한_뒤에만_DECR한다() {
        @SuppressWarnings("unchecked")
        org.mockito.ArgumentCaptor<RedisScript<Long>> captor = org.mockito.ArgumentCaptor.forClass(RedisScript.class);

        guard.tryAcquire(IP, "김선생");
        guard.release(IP, "김선생");

        org.mockito.Mockito.verify(redis, org.mockito.Mockito.times(2))
                .execute(captor.capture(), anyList(), any(Object[].class));
        String releaseScript = captor.getAllValues().get(1).getScriptAsString();
        assertThat(releaseScript.indexOf("EXISTS")).isNotNegative().isLessThan(releaseScript.indexOf("DECR"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void 예약_중_Redis_장애면_통과시킨다() {
        when(redis.execute(any(RedisScript.class), anyList(), any(Object[].class)))
                .thenThrow(new RedisConnectionFailureException("down"));

        assertThat(guard.tryAcquire(IP, "김선생")).isTrue();
    }

    @Test
    @SuppressWarnings("unchecked")
    void 예약_중_Redis_타임아웃도_통과시킨다() {
        when(redis.execute(any(RedisScript.class), anyList(), any(Object[].class)))
                .thenThrow(new QueryTimeoutException("timeout"));

        assertThat(guard.tryAcquire(IP, "김선생")).isTrue();
    }

    @Test
    @SuppressWarnings("unchecked")
    void release_중_Redis_장애는_전파하지_않는다() {
        when(redis.execute(any(RedisScript.class), anyList(), any(Object[].class)))
                .thenThrow(new QueryTimeoutException("timeout"));

        assertThatCode(() -> guard.release(IP, "김선생")).doesNotThrowAnyException();
    }

    @Test
    @SuppressWarnings("unchecked")
    void 스크립트가_null을_돌려주면_통과시킨다() {
        when(redis.execute(any(RedisScript.class), anyList(), any(Object[].class))).thenReturn(null);

        assertThat(guard.tryAcquire(IP, "김선생")).isTrue();
    }
}
