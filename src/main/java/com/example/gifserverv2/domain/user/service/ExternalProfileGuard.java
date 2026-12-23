package com.example.gifserverv2.domain.user.service;

import com.example.gifserverv2.domain.user.entity.Role;
import com.example.gifserverv2.domain.user.exception.ExternalProfileException;
import com.example.gifserverv2.domain.user.repository.ExternalProfileJpaRepository;
import com.example.gifserverv2.global.security.AuthenticatedUser;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * 투표처럼 다중 계정을 막아야 하는 기능 앞에서 부른다. 외부 사용자가 이름·전화번호를 입력하지 않았으면 403 PROFILE_REQUIRED.
 * 파기된 프로필도 입력한 것으로 본다(파기 시점에는 투표가 끝났다는 전제).
 */
@Component
@RequiredArgsConstructor
public class ExternalProfileGuard {

    private final ExternalProfileJpaRepository externalProfileJpaRepository;

    @Transactional(readOnly = true)
    public void requireCompletedProfile(AuthenticatedUser user) {
        if (user == null || user.userId() == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "인증 정보가 필요합니다.");
        }
        if (user.role() != Role.EXTERNAL) {
            return;
        }
        if (!externalProfileJpaRepository.existsByUserId(user.userId())) {
            throw ExternalProfileException.profileRequired();
        }
    }
}
