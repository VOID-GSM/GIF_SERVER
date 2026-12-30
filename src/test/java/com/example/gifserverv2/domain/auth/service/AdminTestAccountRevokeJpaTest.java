package com.example.gifserverv2.domain.auth.service;

import com.example.gifserverv2.domain.auth.exception.AuthException;
import com.example.gifserverv2.domain.auth.repository.RefreshTokenJpaRepository;
import com.example.gifserverv2.domain.user.entity.AdminRole;
import com.example.gifserverv2.domain.user.entity.Role;
import com.example.gifserverv2.domain.user.entity.UserEntity;
import com.example.gifserverv2.domain.user.repository.UserRepository;
import com.example.gifserverv2.domain.user.service.ExternalProfileService;
import com.example.gifserverv2.global.config.OAuthProperties;
import com.example.gifserverv2.global.security.JwtTokenProvider;
import io.jsonwebtoken.Claims;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import team.themoment.datagsm.sdk.oauth.DataGsmOAuthClient;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * 테스트 트랜잭션을 끄고(NOT_SUPPORTED) 실제 AuthService·RefreshTokenService로 호출해,
 * 기동 정리로 회수한 권한이 커밋되고 그 뒤 재발급·인증번호 로그인에 반영되는지 본다.
 */
@DirtiesContext
@DataJpaTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
        "app.teacher-access-code=gif-teacher-2026",
        "app.admin-emails=s24002@gsm.hs.kr"
})
@Import({TeacherCodeSignInService.class, AuthService.class, RefreshTokenService.class,
        OAuthProperties.class, AdminTestAccountRevokeJpaTest.Config.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class AdminTestAccountRevokeJpaTest {

    private static final String CODE = "gif-teacher-2026";

    @TestConfiguration
    static class Config {

        @Bean
        JwtTokenProvider jwtTokenProvider() {
            return new JwtTokenProvider("test-secret-key-for-admin-test-account-revoke-0123", 60);
        }
    }

    @Autowired AuthService authService;
    @Autowired RefreshTokenService refreshTokenService;
    @Autowired TeacherCodeSignInService teacherCodeSignInService;
    @Autowired UserRepository userRepository;
    @Autowired RefreshTokenJpaRepository refreshTokenRepository;
    @Autowired JwtTokenProvider jwtTokenProvider;

    @MockitoBean TeacherCodeAttemptGuard attemptGuard;
    @MockitoBean DataGsmOAuthClient dataGsmOAuthClient;
    @MockitoBean ExternalProfileService externalProfileService;

    @BeforeEach
    void setUp() {
        when(attemptGuard.tryAcquire(any(), any())).thenReturn(true);
    }

    @AfterEach
    void tearDown() {
        refreshTokenRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    void 목록에서_뺀_학생_계정은_기동_정리_뒤_refresh_token으로_재발급할_수_없다() {
        Long userId = userRepository.save(adminTestAccount("s24001@gsm.hs.kr", "김학생")).getId();
        Long otherId = userRepository.save(adminTestAccount("s24003@gsm.hs.kr", "박학생")).getId();
        IssuedRefreshToken issued = refreshTokenService.issue(userId, null);
        IssuedRefreshToken otherIssued = refreshTokenService.issue(otherId, null);

        assertThat(authService.revokeRemovedAdminTestAccounts()).isEqualTo(2);

        assertThatThrownBy(() -> refreshTokenService.reissue(issued.value()))
                .isInstanceOf(AuthException.class);
        assertThatThrownBy(() -> refreshTokenService.reissue(otherIssued.value()))
                .isInstanceOf(AuthException.class);
        for (Long id : List.of(userId, otherId)) {
            UserEntity saved = userRepository.findById(id).orElseThrow();
            assertThat(saved.getAdminRole()).isNull();
            assertThat(saved.getEffectiveRole()).isEqualTo(Role.USER);
        }
    }

    @Test
    void 목록에_남은_학생_계정은_기동_정리_뒤에도_선생님으로_재발급된다() {
        Long userId = userRepository.save(adminTestAccount("s24002@gsm.hs.kr", "이학생")).getId();
        IssuedRefreshToken issued = refreshTokenService.issue(userId, null);

        authService.revokeRemovedAdminTestAccounts();
        ReissueResult reissued = refreshTokenService.reissue(issued.value());

        Claims claims = jwtTokenProvider.parseClaims(reissued.response().accessToken());
        assertThat(claims.get("role", String.class)).isEqualTo(Role.ADMIN.name());
        assertThat(claims.get("adminRole", String.class)).isEqualTo(AdminRole.GENERAL_TEACHER.name());
    }

    @Test
    void 기동_정리_뒤에는_학생_이름으로_인증번호_로그인해도_학생_계정에_연결되지_않는다() {
        Long userId = userRepository.save(adminTestAccount("s24001@gsm.hs.kr", "김학생")).getId();

        authService.revokeRemovedAdminTestAccounts();
        SignInResult result = teacherCodeSignInService.signIn(CODE, "김학생", "10.0.0.1", null);

        assertThat(result.response().userId()).isNotEqualTo(userId);
        assertThat(userRepository.findById(userId).orElseThrow().getAdminRole()).isNull();
    }

    private static UserEntity adminTestAccount(String email, String name) {
        UserEntity user = new UserEntity(email, name, null, Role.ADMIN);
        user.updateAdminAdditionalInfo(AdminRole.GENERAL_TEACHER, name, null, false);
        return user;
    }
}
