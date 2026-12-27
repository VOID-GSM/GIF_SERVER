package com.example.gifserverv2.domain.auth.scheduler;

import com.example.gifserverv2.domain.auth.service.AuthService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * APP_ADMIN_EMAILS에서 뺀 학생 계정의 선생님 권한 회수 (#446).
 * 목록은 환경변수라 바꾸면 재기동되므로 기동할 때 한 번 정리한다.
 * refresh token 재발급·내 정보 수정·인증번호 로그인은 DB 값을 쓰므로 정리 뒤에는 선생님 토큰이 새로 나오지 않는다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AdminTestAccountRevokeScheduler {

    private final AuthService authService;

    @EventListener(ApplicationReadyEvent.class)
    public void revokeOnStartup() {
        try {
            int revoked = authService.revokeRemovedAdminTestAccounts();
            if (revoked > 0) {
                log.warn("[AdminTest] Revoked teacher role of {} student account(s) removed from APP_ADMIN_EMAILS", revoked);
            }
        } catch (Exception e) {
            log.error("[AdminTest] Failed to revoke teacher role of student accounts removed from APP_ADMIN_EMAILS", e);
        }
    }
}
