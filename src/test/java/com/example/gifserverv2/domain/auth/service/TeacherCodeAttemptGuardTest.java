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
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.script.RedisScript;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class TeacherCodeAttemptGuardTest {

    @Mock
    private StringRedisTemplate redis;
    @Mock
    private ValueOperations<String, String> valueOperations;

    private TeacherCodeAttemptGuard guard;

    @BeforeEach
    void setUp() {
        when(redis.opsForValue()).thenReturn(valueOperations);
        guard = new TeacherCodeAttemptGuard(redis);
    }

    @Test
    void 실패가_19회면_통과하고_20회면_차단한다() {
        when(valueOperations.get("teacher-code-fail:1.2.3.4")).thenReturn("19");
        assertThat(guard.isBlocked("1.2.3.4")).isFalse();

        when(valueOperations.get("teacher-code-fail:1.2.3.4")).thenReturn("20");
        assertThat(guard.isBlocked("1.2.3.4")).isTrue();
    }

    @Test
    void 키가_없으면_차단하지_않는다() {
        when(valueOperations.get(anyString())).thenReturn(null);

        assertThat(guard.isBlocked("1.2.3.4")).isFalse();
    }

    @Test
    void 조회_중_Redis_장애면_통과시킨다() {
        when(valueOperations.get(anyString())).thenThrow(new RedisConnectionFailureException("down"));

        assertThat(guard.isBlocked("1.2.3.4")).isFalse();
    }

    @Test
    @SuppressWarnings("unchecked")
    void 실패_기록_중_Redis_장애는_전파하지_않는다() {
        when(redis.execute(any(RedisScript.class), anyList(), any(Object[].class)))
                .thenThrow(new QueryTimeoutException("timeout"));

        assertThatCode(() -> guard.recordFailure("1.2.3.4")).doesNotThrowAnyException();
    }

    @Test
    @SuppressWarnings("unchecked")
    void 실패_기록은_IP_키와_600초_TTL로_스크립트를_실행한다() {
        guard.recordFailure("1.2.3.4");

        verify(redis).execute(any(RedisScript.class), eq(List.of("teacher-code-fail:1.2.3.4")), eq("600"));
    }

    @Test
    void IP가_없으면_unknown_키를_쓴다() {
        when(valueOperations.get("teacher-code-fail:unknown")).thenReturn("20");

        assertThat(guard.isBlocked(null)).isTrue();
        assertThat(guard.isBlocked("")).isTrue();
    }
}
