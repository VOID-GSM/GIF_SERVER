package com.example.gifserverv2.domain.user.service;

import com.example.gifserverv2.domain.auth.dto.response.CreateTermsAgreementResponse;
import com.example.gifserverv2.domain.auth.exception.AuthException;
import com.example.gifserverv2.domain.user.entity.Role;
import com.example.gifserverv2.domain.user.entity.UserEntity;
import com.example.gifserverv2.domain.user.repository.UserRepository;
import com.example.gifserverv2.global.security.AuthenticatedUser;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;

@Service
@RequiredArgsConstructor
public class TermsAgreementService {

    private final UserRepository userRepository;
    private final Clock clock;

    @Transactional
    public CreateTermsAgreementResponse agree(AuthenticatedUser caller) {
        if (caller == null || caller.userId() == null) {
            throw AuthException.userNotFound();
        }
        UserEntity user = userRepository.findById(caller.userId())
                .orElseThrow(AuthException::userNotFound);
        if (user.getEffectiveRole() != Role.USER) {
            throw AuthException.termsNotRequired();
        }
        user.agreeTerms(Instant.now(clock));
        return CreateTermsAgreementResponse.from(user);
    }
}
