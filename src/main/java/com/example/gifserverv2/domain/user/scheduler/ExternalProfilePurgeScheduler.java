package com.example.gifserverv2.domain.user.scheduler;

import com.example.gifserverv2.domain.user.service.ExternalProfileService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;

/**
 * 외부 사용자 이름·전화번호 파기 (#351).
 * 연 1회 cron 은 실패하면 1년 뒤에야 다시 돌고, 매시 실행은 몇 ms 일찍 깨거나 직전 가입이 늦게 커밋되면 한 시간 밀린다.
 * 그래서 매분 확인한다. 파기 시각 전에는 메모리 비교만, 파기 후에는 남은 행 존재 조회만 한다.
 * 서버가 꺼져 있었거나 실패했으면 기동 직후 또는 다음 분에 처리한다.
 * ApplicationReadyEvent 는 SchemaPatchRunner(ApplicationRunner) 뒤에 와서 테이블이 생긴 뒤 실행된다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ExternalProfilePurgeScheduler {

    private final ExternalProfileService externalProfileService;

    @Scheduled(cron = "0 * * * * *", zone = "Asia/Seoul")
    public void purgeEveryMinute() {
        purge();
    }

    @EventListener(ApplicationReadyEvent.class)
    public void purgeOnStartup() {
        purge();
    }

    private void purge() {
        try {
            externalProfileService.purgeIfDue(Instant.now());
        } catch (Exception e) {
            log.error("[ExternalProfilePurge] Failed to purge external profiles; will retry next minute", e);
        }
    }
}
