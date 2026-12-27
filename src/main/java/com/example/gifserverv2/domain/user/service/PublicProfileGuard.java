package com.example.gifserverv2.domain.user.service;

import com.example.gifserverv2.domain.user.entity.AccountType;
import com.example.gifserverv2.domain.user.entity.UserEntity;
import com.example.gifserverv2.domain.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * 다른 사용자의 공개 프로필·활동 기록·장착 띤을 보여 주기 전에 부른다.
 * 선생님 계정은 존재 여부를 드러내지 않도록 없는 사용자와 같이 404.
 */
@Component
@RequiredArgsConstructor
public class PublicProfileGuard {

    private final UserRepository userRepository;

    @Transactional(readOnly = true)
    public UserEntity requireVisibleUser(Long userId) {
        UserEntity user = userRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "사용자를 찾을 수 없습니다."));
        if (AccountType.of(user) == AccountType.TEACHER) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "사용자를 찾을 수 없습니다.");
        }
        return user;
    }
}
