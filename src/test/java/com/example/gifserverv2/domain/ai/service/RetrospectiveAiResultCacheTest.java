package com.example.gifserverv2.domain.ai.service;

import com.example.gifserverv2.domain.ai.service.RetrospectiveAiResultCache.Action;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;

class RetrospectiveAiResultCacheTest {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    private static class MutableClock extends Clock {
        private Instant now;

        MutableClock(String instant) {
            this.now = Instant.parse(instant);
        }

        void set(String instant) {
            this.now = Instant.parse(instant);
        }

        @Override
        public ZoneId getZone() {
            return SEOUL;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    @Test
    void 저장한_결과는_같은_사용자_기능_입력으로_찾는다() {
        RetrospectiveAiResultCache cache = new RetrospectiveAiResultCache(new MutableClock("2026-11-06T03:00:00Z"));
        cache.put(1L, Action.POLISH, "hash-a", "결과");

        assertThat(cache.find(1L, Action.POLISH, "hash-a", String.class)).contains("결과");
    }

    @Test
    void 입력_기능_사용자가_하나라도_다르면_찾지_못한다() {
        RetrospectiveAiResultCache cache = new RetrospectiveAiResultCache(new MutableClock("2026-11-06T03:00:00Z"));
        cache.put(1L, Action.POLISH, "hash-a", "결과");

        assertThat(cache.find(1L, Action.POLISH, "hash-b", String.class)).isEmpty();
        assertThat(cache.find(1L, Action.PORTFOLIO, "hash-a", String.class)).isEmpty();
        assertThat(cache.find(2L, Action.POLISH, "hash-a", String.class)).isEmpty();
    }

    @Test
    void 한국_시간_날짜가_바뀌면_찾지_못하고_지운다() {
        MutableClock clock = new MutableClock("2026-11-06T14:59:00Z"); // 11/06 23:59 KST
        RetrospectiveAiResultCache cache = new RetrospectiveAiResultCache(clock);
        cache.put(1L, Action.POLISH, "hash-a", "결과");

        clock.set("2026-11-06T15:00:00Z"); // 11/07 00:00 KST
        assertThat(cache.find(1L, Action.POLISH, "hash-a", String.class)).isEmpty();
        assertThat(cache.size()).isZero();
    }

    @Test
    void 같은_사용자_기능에_다른_입력을_저장하면_이전_결과를_덮어쓴다() {
        RetrospectiveAiResultCache cache = new RetrospectiveAiResultCache(new MutableClock("2026-11-06T03:00:00Z"));
        cache.put(1L, Action.POLISH, "hash-a", "결과 A");
        cache.put(1L, Action.POLISH, "hash-b", "결과 B");

        assertThat(cache.find(1L, Action.POLISH, "hash-a", String.class)).isEmpty();
        assertThat(cache.find(1L, Action.POLISH, "hash-b", String.class)).contains("결과 B");
        assertThat(cache.size()).isEqualTo(1);
    }

    @Test
    void 상한에_닿으면_지난_날짜_항목을_지우고_그래도_가득_차면_저장하지_않는다() {
        MutableClock clock = new MutableClock("2026-11-06T03:00:00Z");
        RetrospectiveAiResultCache cache = new RetrospectiveAiResultCache(clock, 2);
        cache.put(1L, Action.POLISH, "hash", "어제 1");
        cache.put(2L, Action.POLISH, "hash", "어제 2");

        clock.set("2026-11-07T03:00:00Z");
        assertThat(cache.put(3L, Action.POLISH, "hash", "오늘 3")).isTrue();
        assertThat(cache.size()).isEqualTo(1);
        assertThat(cache.put(4L, Action.POLISH, "hash", "오늘 4")).isTrue();

        assertThat(cache.put(5L, Action.POLISH, "hash", "오늘 5")).isFalse();
        assertThat(cache.find(5L, Action.POLISH, "hash", String.class)).isEmpty();
        assertThat(cache.put(3L, Action.POLISH, "hash-new", "오늘 3 새 결과")).isTrue();
        assertThat(cache.find(3L, Action.POLISH, "hash-new", String.class)).contains("오늘 3 새 결과");
        assertThat(cache.size()).isEqualTo(2);
    }
}
