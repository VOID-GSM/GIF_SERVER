package com.example.gifserverv2.domain.award.service;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

/**
 * 기본은 시스템 시각이고, set 으로 고정할 수 있는 테스트용 시계. 테스트가 끝나면 reset 한다.
 */
public class MutableClock extends Clock {

    private final ZoneId zone = ZoneId.systemDefault();
    private Instant fixed;

    public void set(LocalDateTime now) {
        this.fixed = now.atZone(zone).toInstant();
    }

    public void reset() {
        this.fixed = null;
    }

    @Override
    public ZoneId getZone() {
        return zone;
    }

    @Override
    public Clock withZone(ZoneId zone) {
        throw new UnsupportedOperationException();
    }

    @Override
    public Instant instant() {
        return fixed != null ? fixed : Instant.now();
    }

    @TestConfiguration
    public static class Config {
        @Bean
        MutableClock clock() {
            return new MutableClock();
        }
    }
}
