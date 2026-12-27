package com.example.gifserverv2.domain.user.service;

import com.example.gifserverv2.domain.auth.dto.response.CreateTermsAgreementResponse;
import com.example.gifserverv2.domain.auth.exception.AuthErrorCode;
import com.example.gifserverv2.domain.auth.exception.AuthException;
import com.example.gifserverv2.domain.user.entity.ClientRole;
import com.example.gifserverv2.domain.user.entity.Role;
import com.example.gifserverv2.domain.user.entity.UserEntity;
import com.example.gifserverv2.domain.user.repository.UserRepository;
import com.example.gifserverv2.global.security.AuthenticatedUser;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect"
})
@Import({TermsAgreementService.class, TermsAgreementServiceTest.FixedClockConfig.class})
class TermsAgreementServiceTest {

    static final Instant NOW = Instant.parse("2026-12-27T03:00:00Z");

    @TestConfiguration
    static class FixedClockConfig {
        @Bean
        Clock clock() {
            return Clock.fixed(NOW, ZoneOffset.UTC);
        }
    }

    @Autowired TermsAgreementService termsAgreementService;
    @Autowired UserRepository userRepository;
    @Autowired EntityManager em;

    @Test
    void 처음_로그인한_재학생은_약관_미동의_상태다() {
        UserEntity student = userRepository.save(new UserEntity("s@gsm.hs.kr", "학생", "2101", Role.USER));

        assertThat(student.isTermsAgreed()).isFalse();
        assertThat(student.getTermsAgreedAt()).isNull();
    }

    @Test
    void 재학생이_동의하면_동의_시각이_저장된다() {
        Long id = userRepository.save(new UserEntity("s@gsm.hs.kr", "학생", "2101", Role.USER)).getId();

        CreateTermsAgreementResponse response = termsAgreementService.agree(principal(id, Role.USER));
        em.flush();
        em.clear();

        assertThat(response.termsAgreed()).isTrue();
        assertThat(response.termsAgreedAt()).isEqualTo(NOW);
        UserEntity reloaded = userRepository.findById(id).orElseThrow();
        assertThat(reloaded.getTermsAgreedAt()).isEqualTo(NOW);
        assertThat(reloaded.isTermsAgreed()).isTrue();
    }

    @Test
    void 이미_동의했으면_처음_동의한_시각을_유지한다() {
        UserEntity student = new UserEntity("s@gsm.hs.kr", "학생", "2101", Role.USER);
        Instant first = Instant.parse("2026-12-01T00:00:00Z");
        student.agreeTerms(first);
        Long id = userRepository.save(student).getId();

        CreateTermsAgreementResponse response = termsAgreementService.agree(principal(id, Role.USER));

        assertThat(response.termsAgreedAt()).isEqualTo(first);
    }

    @Test
    void 팀이_있는_재학생도_동의_대상이다() {
        UserEntity student = new UserEntity("s@gsm.hs.kr", "학생", "2101", Role.USER);
        student.updateClientAdditionalInfo(ClientRole.LEADER);

        assertThat(student.isTermsAgreed()).isFalse();
    }

    @Test
    void 선생님과_외부_사용자는_약관_동의_대상이_아니다() {
        UserEntity teacher = userRepository.save(new UserEntity("t@gsm.hs.kr", "선생님", null, Role.ADMIN));
        UserEntity external = userRepository.save(new UserEntity("g@gmail.com", "게스트", null, Role.EXTERNAL));

        assertThat(teacher.isTermsAgreed()).isTrue();
        assertThat(external.isTermsAgreed()).isTrue();
        for (UserEntity user : new UserEntity[]{teacher, external}) {
            assertThatThrownBy(() -> termsAgreementService.agree(principal(user.getId(), user.getRole())))
                    .isInstanceOfSatisfying(AuthException.class,
                            e -> assertThat(e.getErrorCode()).isEqualTo(AuthErrorCode.TERMS_NOT_REQUIRED));
        }
    }

    @Test
    void 없는_사용자는_USER_NOT_FOUND다() {
        assertThatThrownBy(() -> termsAgreementService.agree(principal(9999L, Role.USER)))
                .isInstanceOfSatisfying(AuthException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(AuthErrorCode.USER_NOT_FOUND));
    }

    private AuthenticatedUser principal(Long userId, Role role) {
        return new AuthenticatedUser(userId, "user@test.com", "사용자", null, role, null, null, false, null);
    }
}
