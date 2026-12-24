package com.example.gifserverv2.global.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

@Configuration
public class ClockConfig {

    // 기존 LocalDateTime.now() 와 같게 서버 기본 시간대(Asia/Seoul)를 쓴다. 테스트에서 시각을 고정할 수 있게 빈으로 둔다
    @Bean
    public Clock clock() {
        return Clock.systemDefaultZone();
    }
}
