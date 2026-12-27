package com.example.gifserverv2.domain.award.scheduler;

import com.example.gifserverv2.domain.award.service.AwardSettingService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 투표가 끝나기 전에 공개한 수상팀을 투표가 끝난 뒤 확정한다.
 * 종료 시각은 보통 분 단위라, 종료 직전에 들어온 투표가 커밋될 시간을 두려고 매분 30초에 확인한다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AwardWinnerFinalizeScheduler {

    private final AwardSettingService awardSettingService;

    @Scheduled(cron = "30 * * * * *", zone = "Asia/Seoul")
    public void finalizeEveryMinute() {
        try {
            awardSettingService.finalizePublishedWinners();
        } catch (Exception e) {
            log.error("[AwardWinnerFinalize] Failed to finalize published winners; will retry next minute", e);
        }
    }
}
