package com.example.gifserverv2.domain.auth.service;

import com.example.gifserverv2.domain.auth.dto.request.AdminAdditionalInfoRequest;
import com.example.gifserverv2.domain.auth.dto.request.UpdateCurrentUserRequest;
import com.example.gifserverv2.domain.auth.dto.response.OAuthSignInResponse;
import com.example.gifserverv2.domain.auth.exception.AuthErrorCode;
import com.example.gifserverv2.domain.auth.exception.AuthException;
import com.example.gifserverv2.domain.auth.repository.RefreshTokenJpaRepository;
import com.example.gifserverv2.domain.user.entity.AdminRole;
import com.example.gifserverv2.domain.user.entity.Role;
import com.example.gifserverv2.domain.user.entity.UserEntity;
import com.example.gifserverv2.domain.user.repository.UserRepository;
import com.example.gifserverv2.domain.user.service.ExternalProfileService;
import com.example.gifserverv2.domain.user.service.UserService;
import com.example.gifserverv2.global.config.OAuthProperties;
import com.example.gifserverv2.global.security.AuthenticatedUser;
import com.example.gifserverv2.global.security.JwtTokenProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import team.themoment.datagsm.sdk.oauth.DataGsmOAuthClient;
import team.themoment.datagsm.sdk.oauth.model.AccountObjectType;
import team.themoment.datagsm.sdk.oauth.model.AccountStatus;
import team.themoment.datagsm.sdk.oauth.model.Teacher;
import team.themoment.datagsm.sdk.oauth.model.TokenResponse;
import team.themoment.datagsm.sdk.oauth.model.UserInfo;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * 테스트 트랜잭션을 끄고(NOT_SUPPORTED) 실제 AuthService·RefreshTokenService로 호출해,
 * 계정 연결 표시와 refresh token이 실제로 커밋되는지까지 본다.
 */
// 이 클래스만 쓰는 컨텍스트가 캐시에 남아 전체 테스트 실행 시 힙이 부족해지지 않게 닫는다
@DirtiesContext
@DataJpaTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
        "app.teacher-access-code=gif-teacher-2026"
})
@Import({TeacherCodeSignInService.class, AuthService.class, RefreshTokenService.class, AdditionalInfoService.class,
        UserService.class, OAuthProperties.class, TeacherCodeSignInJpaTest.Config.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class TeacherCodeSignInJpaTest {

    private static final String CODE = "gif-teacher-2026";
    private static final String IP = "10.0.0.1";
    private static final String REDIRECT_URI = "https://admin.example.com/callback";
    private static final String TEACHER_EMAIL = "teacher@gsm.hs.kr";

    @TestConfiguration
    static class Config {

        @Bean
        JwtTokenProvider jwtTokenProvider() {
            return new JwtTokenProvider("test-secret-key-for-teacher-code-sign-in-0123456789", 60);
        }
    }

    @Autowired TeacherCodeSignInService teacherCodeSignInService;
    @Autowired AdditionalInfoService additionalInfoService;
    @Autowired UserService userService;
    @Autowired RefreshTokenService refreshTokenService;
    @Autowired UserRepository userRepository;
    @Autowired RefreshTokenJpaRepository refreshTokenRepository;
    @Autowired AuthService authService;
    @Autowired OAuthProperties oauthProperties;
    @Autowired PlatformTransactionManager transactionManager;

    @MockitoBean TeacherCodeAttemptGuard attemptGuard;
    @MockitoBean DataGsmOAuthClient dataGsmOAuthClient;
    @MockitoBean ExternalProfileService externalProfileService;
    @MockitoBean GithubOAuthClient githubOAuthClient;

    @BeforeEach
    void setUp() {
        when(attemptGuard.tryAcquire(any(), any())).thenReturn(true);
        oauthProperties.getDatagsm().setRedirectUris(List.of(REDIRECT_URI));
        TokenResponse tokenResponse = new TokenResponse();
        tokenResponse.setAccessToken("dg-token");
        tokenResponse.setScope("datagsm:account_read datagsm:student_read");
        when(dataGsmOAuthClient.exchangeCodeForToken("code", REDIRECT_URI, "verifier")).thenReturn(tokenResponse);
    }

    @AfterEach
    void tearDown() {
        refreshTokenRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    void 처음_로그인하면_연결된_계정이_커밋되고_다시_로그인하면_같은_계정을_쓴다() {
        SignInResult first = teacherCodeSignInService.signIn(CODE, "김선생", IP, null);
        SignInResult second = teacherCodeSignInService.signIn(CODE, "김선생", IP, null);

        assertThat(second.response().userId()).isEqualTo(first.response().userId());
        assertThat(userRepository.count()).isEqualTo(1);
        UserEntity saved = userRepository.findById(first.response().userId()).orElseThrow();
        assertThat(saved.getRole()).isEqualTo(Role.ADMIN);
        assertThat(saved.getAdminRole()).isNull();
        assertThat(saved.getEmail()).isEqualTo(TeacherCodeEmail.of("김선생"));
        assertThat(saved.isTeacherCodeLinked()).isTrue();
        assertThat(first.response().accessToken()).isNotBlank();
        assertThat(first.refreshToken().value()).isNotBlank();
    }

    @Test
    void 로그인하면_연결된_기존_DataGSM_계정에_teacherCodeLinked가_저장된다() {
        Long userId = userRepository.save(givenTeacher("t@gsm.hs.kr", "정선생", AdminRole.MAJOR_TEACHER)).getId();
        assertThat(userRepository.findById(userId).orElseThrow().isTeacherCodeLinked()).isFalse();

        SignInResult result = teacherCodeSignInService.signIn(CODE, "정선생", IP, null);

        assertThat(result.response().userId()).isEqualTo(userId);
        UserEntity saved = userRepository.findById(userId).orElseThrow();
        assertThat(saved.isTeacherCodeLinked()).isTrue();
        assertThat(saved.getEmail()).isEqualTo("t@gsm.hs.kr");
        assertThat(saved.getAdminRole()).isEqualTo(AdminRole.MAJOR_TEACHER);
    }

    @Test
    void 이전_refresh_token을_넘기면_로그인_뒤_그_토큰은_재발급에_쓸_수_없다() {
        SignInResult first = teacherCodeSignInService.signIn(CODE, "김선생", IP, null);

        SignInResult second = teacherCodeSignInService.signIn(CODE, "김선생", IP, first.refreshToken().value());

        assertThatThrownBy(() -> refreshTokenService.reissue(first.refreshToken().value()))
                .isInstanceOf(AuthException.class);
        assertThat(refreshTokenService.reissue(second.refreshToken().value()).response().accessToken()).isNotBlank();
    }

    @Test
    void 합성_계정이_추가정보에서_다른_이름을_보내면_403이고_이름과_역할이_바뀌지_않는다() {
        Long userId = teacherCodeSignInService.signIn(CODE, "김선생", IP, null).response().userId();

        assertNameFixed(() -> additionalInfoService.updateAdminAdditionalInfo(userId,
                new AdminAdditionalInfoRequest(AdminRole.MAJOR_TEACHER, "김철수", false)));

        UserEntity saved = userRepository.findById(userId).orElseThrow();
        assertThat(saved.getName()).isEqualTo("김선생");
        assertThat(saved.getAdminRole()).isNull();
        OAuthSignInResponse again = teacherCodeSignInService.signIn(CODE, "김선생", IP, null).response();
        assertThat(again.userId()).isEqualTo(userId);
        assertThat(userRepository.count()).isEqualTo(1);
    }

    @Test
    void 합성_계정이_공백만_다른_같은_이름을_추가정보로_보내면_통과한다() {
        Long userId = teacherCodeSignInService.signIn(CODE, "김 선생", IP, null).response().userId();

        additionalInfoService.updateAdminAdditionalInfo(userId,
                new AdminAdditionalInfoRequest(AdminRole.MAJOR_TEACHER, "  김  선생 ", false));

        UserEntity saved = userRepository.findById(userId).orElseThrow();
        assertThat(saved.getName()).isEqualTo("김 선생");
        assertThat(saved.getAdminRole()).isEqualTo(AdminRole.MAJOR_TEACHER);
    }

    @Test
    void 합성_계정은_내_정보_수정으로_이름을_바꿀_수_없고_같은_이름은_통과한다() {
        Long userId = teacherCodeSignInService.signIn(CODE, "김선생", IP, null).response().userId();
        additionalInfoService.updateAdminAdditionalInfo(userId,
                new AdminAdditionalInfoRequest(AdminRole.GENERAL_TEACHER, "김선생", false));
        AuthenticatedUser caller = new AuthenticatedUser(userId, TeacherCodeEmail.of("김선생"), "김선생", null,
                Role.ADMIN, AdminRole.GENERAL_TEACHER, null, false, null);

        assertNameFixed(() -> userService.updateCurrentUser(caller,
                new UpdateCurrentUserRequest("김철수", null, null, null, null)));
        assertThat(userRepository.findById(userId).orElseThrow().getName()).isEqualTo("김선생");

        userService.updateCurrentUser(caller, new UpdateCurrentUserRequest(" 김선생 ", null, null, "2팀", null));
        UserEntity saved = userRepository.findById(userId).orElseThrow();
        assertThat(saved.getName()).isEqualTo("김선생");
        assertThat(saved.getAdminTeam()).isEqualTo("2팀");
    }

    @Test
    void DataGSM_계정은_내_정보_수정으로_이름을_정규화해_바꿀_수_있다() {
        Long userId = userRepository.save(givenTeacher(TEACHER_EMAIL, "정선생", AdminRole.MAJOR_TEACHER)).getId();
        AuthenticatedUser caller = new AuthenticatedUser(userId, TEACHER_EMAIL, "정선생", null,
                Role.ADMIN, AdminRole.MAJOR_TEACHER, null, false, null);

        userService.updateCurrentUser(caller, new UpdateCurrentUserRequest("  정  선생 ", null, null, null, null));

        assertThat(userRepository.findById(userId).orElseThrow().getName()).isEqualTo("정 선생");
    }

    @Test
    void 추가정보에_연속_공백_이름으로_저장하면_정규화되어_인증번호_로그인과_연결된다() {
        Long userId = userRepository.save(new UserEntity(TEACHER_EMAIL, "임시", null, Role.ADMIN)).getId();

        additionalInfoService.updateAdminAdditionalInfo(userId,
                new AdminAdditionalInfoRequest(AdminRole.MAJOR_TEACHER, "김  선생", false));

        assertThat(userRepository.findById(userId).orElseThrow().getName()).isEqualTo("김 선생");
        SignInResult result = teacherCodeSignInService.signIn(CODE, "김 선생 ", IP, null);
        assertThat(result.response().userId()).isEqualTo(userId);
        assertThat(userRepository.count()).isEqualTo(1);
    }

    @Test
    void 추가정보_이름이_공백뿐이면_400() {
        Long userId = userRepository.save(new UserEntity(TEACHER_EMAIL, "임시", null, Role.ADMIN)).getId();

        assertThatThrownBy(() -> additionalInfoService.updateAdminAdditionalInfo(userId,
                new AdminAdditionalInfoRequest(AdminRole.MAJOR_TEACHER, "  ", false)))
                .isInstanceOfSatisfying(AuthException.class, e -> {
                    assertThat(e.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(e.getErrorCode()).isEqualTo(AuthErrorCode.TEACHER_NAME_INVALID);
                });
        assertThat(userRepository.findById(userId).orElseThrow().getName()).isEqualTo("임시");
    }

    @Test
    void 이름_50자는_로그인되고_51자는_400이고_계정을_만들지_않는다() {
        SignInResult result = teacherCodeSignInService.signIn(CODE, "가".repeat(50), IP, null);
        assertThat(userRepository.findById(result.response().userId()).orElseThrow().getName()).isEqualTo("가".repeat(50));

        assertStatus(() -> teacherCodeSignInService.signIn(CODE, "가".repeat(51), IP, null), HttpStatus.BAD_REQUEST);
        assertThat(userRepository.count()).isEqualTo(1);
    }

    @Test
    void 인증번호로_만든_계정은_DataGSM_첫_로그인에서_실제_이메일로_이어지고_다시_인증번호로_로그인된다() {
        Long userId = teacherCodeSignInService.signIn(CODE, "김선생", IP, null).response().userId();
        additionalInfoService.updateAdminAdditionalInfo(userId,
                new AdminAdditionalInfoRequest(AdminRole.GENERAL_TEACHER, "김선생", true));
        givenDataGsmTeacher("김선생");

        SignInResult dataGsm = authService.signIn("code", REDIRECT_URI, "verifier", null);

        assertThat(dataGsm.response().userId()).isEqualTo(userId);
        assertThat(dataGsm.response().email()).isEqualTo(TEACHER_EMAIL);
        assertThat(userRepository.count()).isEqualTo(1);
        UserEntity adopted = userRepository.findById(userId).orElseThrow();
        assertThat(adopted.getEmail()).isEqualTo(TEACHER_EMAIL);
        assertThat(adopted.getAdminRole()).isEqualTo(AdminRole.GENERAL_TEACHER);
        assertThat(adopted.isGradeHead()).isTrue();
        assertThat(adopted.isTeacherCodeLinked()).isTrue();

        SignInResult byCode = teacherCodeSignInService.signIn(CODE, "김선생", IP, null);
        assertThat(byCode.response().userId()).isEqualTo(userId);
        assertThat(byCode.response().email()).isEqualTo(TEACHER_EMAIL);

        assertThat(authService.signIn("code", REDIRECT_URI, "verifier", null).response().userId()).isEqualTo(userId);
        assertThat(userRepository.count()).isEqualTo(1);
    }

    @Test
    void 이어진_계정은_DataGSM_로그인_뒤에도_MASTER를_고를_수_없다() {
        Long userId = teacherCodeSignInService.signIn(CODE, "김선생", IP, null).response().userId();
        givenDataGsmTeacher("김선생");
        authService.signIn("code", REDIRECT_URI, "verifier", null);

        assertTeacherCodeRoleForbidden(() -> additionalInfoService.updateAdminAdditionalInfo(userId,
                new AdminAdditionalInfoRequest(AdminRole.MASTER, "김선생", false)));
    }

    @Test
    void 이어진_계정은_실제_이메일이라_이름_고정이_풀린다() {
        Long userId = teacherCodeSignInService.signIn(CODE, "김선생", IP, null).response().userId();
        givenDataGsmTeacher("김선생");
        authService.signIn("code", REDIRECT_URI, "verifier", null);

        additionalInfoService.updateAdminAdditionalInfo(userId,
                new AdminAdditionalInfoRequest(AdminRole.MAJOR_TEACHER, "김철수", false));

        assertThat(userRepository.findById(userId).orElseThrow().getName()).isEqualTo("김철수");
    }

    @Test
    void 같은_이름의_합성_계정이_둘이면_DataGSM_로그인은_이어_쓰지_않고_새_계정을_만든다() {
        Long first = teacherCodeSignInService.signIn(CODE, "김선생", IP, null).response().userId();
        Long second = userRepository.save(new UserEntity(TeacherCodeEmail.of("다른이름"), "김선생", null, Role.ADMIN)).getId();
        givenDataGsmTeacher("김선생");

        SignInResult dataGsm = authService.signIn("code", REDIRECT_URI, "verifier", null);

        assertThat(dataGsm.response().userId()).isNotIn(first, second);
        assertThat(userRepository.count()).isEqualTo(3);
        assertThat(userRepository.findById(first).orElseThrow().getEmail()).isEqualTo(TeacherCodeEmail.of("김선생"));
        assertThat(userRepository.findById(second).orElseThrow().getEmail()).isEqualTo(TeacherCodeEmail.of("다른이름"));
    }

    @Test
    void 같은_이름의_합성_계정이_MASTER면_이어_쓰지_않는다() {
        UserEntity master = new UserEntity(TeacherCodeEmail.of("김선생"), "김선생", null, Role.ADMIN);
        master.updateAdminAdditionalInfo(AdminRole.MASTER, "김선생", null, false);
        Long masterId = userRepository.save(master).getId();
        givenDataGsmTeacher("김선생");

        SignInResult dataGsm = authService.signIn("code", REDIRECT_URI, "verifier", null);

        assertThat(dataGsm.response().userId()).isNotEqualTo(masterId);
        assertThat(userRepository.findById(masterId).orElseThrow().getEmail()).isEqualTo(TeacherCodeEmail.of("김선생"));
    }

    @Test
    void 이름_잠금_조회는_H2에서_id_순으로_실행된다() {
        userRepository.save(new UserEntity("a@gsm.hs.kr", "박선생", null, Role.ADMIN));
        userRepository.save(new UserEntity("b@gsm.hs.kr", "박선생", null, Role.ADMIN));
        userRepository.save(new UserEntity("c@gsm.hs.kr", "다른선생", null, Role.ADMIN));

        List<UserEntity> locked = new TransactionTemplate(transactionManager)
                .execute(status -> userRepository.findAllByNameForUpdate("박선생"));

        assertThat(locked).extracting(UserEntity::getEmail).containsExactly("a@gsm.hs.kr", "b@gsm.hs.kr");
    }

    @Test
    void 이메일_잠금_조회와_id_잠금_조회도_H2에서_실행된다() {
        Long id = userRepository.save(new UserEntity("a@gsm.hs.kr", "박선생", null, Role.ADMIN)).getId();
        TransactionTemplate tx = new TransactionTemplate(transactionManager);

        Optional<UserEntity> byEmail = tx.execute(status -> userRepository.findByEmailForUpdate("a@gsm.hs.kr"));
        Optional<UserEntity> missing = tx.execute(status -> userRepository.findByEmailForUpdate("none@gsm.hs.kr"));
        Optional<UserEntity> byId = tx.execute(status -> userRepository.findByIdForUpdate(id));

        assertThat(byEmail).map(UserEntity::getId).contains(id);
        assertThat(missing).isEmpty();
        assertThat(byId).isPresent();
    }

    @Test
    void 동명이인이면_409이고_어느_계정도_연결하지_않는다() {
        userRepository.save(new UserEntity("a@gsm.hs.kr", "박선생", null, Role.ADMIN));
        userRepository.save(new UserEntity("b@gsm.hs.kr", "박선생", null, Role.ADMIN));

        assertStatus(() -> teacherCodeSignInService.signIn(CODE, "박선생", IP, null), HttpStatus.CONFLICT);
        assertThat(userRepository.findAll()).noneMatch(UserEntity::isTeacherCodeLinked);
        assertThat(refreshTokenRepository.count()).isZero();
    }

    @Test
    void 새_합성_계정은_추가정보에서_MASTER_VOID를_고를_수_없다() {
        Long userId = teacherCodeSignInService.signIn(CODE, "이선생", IP, null).response().userId();

        for (AdminRole target : new AdminRole[]{AdminRole.MASTER, AdminRole.VOID}) {
            assertTeacherCodeRoleForbidden(() -> additionalInfoService.updateAdminAdditionalInfo(userId,
                    new AdminAdditionalInfoRequest(target, "이선생", false)));
        }
        assertThat(userRepository.findById(userId).orElseThrow().getAdminRole()).isNull();
    }

    @Test
    void 새_합성_계정도_교과_선생님은_추가정보에서_고를_수_있다() {
        Long userId = teacherCodeSignInService.signIn(CODE, "이선생", IP, null).response().userId();

        additionalInfoService.updateAdminAdditionalInfo(userId,
                new AdminAdditionalInfoRequest(AdminRole.GENERAL_TEACHER, "이선생", false));

        assertThat(userRepository.findById(userId).orElseThrow().getAdminRole()).isEqualTo(AdminRole.GENERAL_TEACHER);
    }

    @ParameterizedTest
    @EnumSource(value = AdminRole.class, names = {"MASTER", "VOID"})
    void 연결된_DataGSM_계정은_reissue_이후에도_MASTER_VOID를_고를_수_없다(AdminRole target) {
        Long userId = userRepository.save(givenTeacher("t2@gsm.hs.kr", "정선생", AdminRole.MAJOR_TEACHER)).getId();
        SignInResult signedIn = teacherCodeSignInService.signIn(CODE, "정선생", IP, null);
        assertThat(signedIn.response().userId()).isEqualTo(userId);

        ReissueResult reissued = refreshTokenService.reissue(signedIn.refreshToken().value());
        assertThat(reissued.response().accessToken()).isNotBlank();

        assertTeacherCodeRoleForbidden(() -> additionalInfoService.updateAdminAdditionalInfo(userId,
                new AdminAdditionalInfoRequest(target, "정선생", false)));
        assertTeacherCodeRoleForbidden(() -> userService.updateCurrentUser(caller(userId, AdminRole.MAJOR_TEACHER),
                new UpdateCurrentUserRequest(null, null, target, null, null)));
        assertThat(userRepository.findById(userId).orElseThrow().getAdminRole()).isEqualTo(AdminRole.MAJOR_TEACHER);
    }

    @Test
    void 연결되지_않은_DataGSM_선생님은_기존처럼_추가정보에서_MASTER를_고를_수_있다() {
        Long userId = userRepository.save(new UserEntity("t@gsm.hs.kr", "최선생", null, Role.ADMIN)).getId();

        additionalInfoService.updateAdminAdditionalInfo(userId,
                new AdminAdditionalInfoRequest(AdminRole.MASTER, "최선생", false));

        assertThat(userRepository.findById(userId).orElseThrow().getAdminRole()).isEqualTo(AdminRole.MASTER);
    }

    @Test
    void 연결되지_않은_DataGSM_선생님이_VOID를_고르면_기존_selfAssignment_규칙대로_403() {
        Long userId = userRepository.save(new UserEntity("t@gsm.hs.kr", "최선생", null, Role.ADMIN)).getId();

        assertThatThrownBy(() -> additionalInfoService.updateAdminAdditionalInfo(userId,
                new AdminAdditionalInfoRequest(AdminRole.VOID, "최선생", false)))
                .isInstanceOfSatisfying(ResponseStatusException.class, e -> {
                    assertThat(e).isNotInstanceOf(AuthException.class);
                    assertThat(e.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(e.getReason()).isEqualTo("VOID 권한은 직접 지정할 수 없습니다.");
                });
        assertThat(userRepository.findById(userId).orElseThrow().getAdminRole()).isNull();
    }

    private void givenDataGsmTeacher(String name) {
        Teacher teacher = new Teacher();
        teacher.setName(name);
        teacher.setEmail(TEACHER_EMAIL);
        UserInfo userInfo = new UserInfo();
        userInfo.setEmail(TEACHER_EMAIL);
        userInfo.setStatus(AccountStatus.ACTIVE);
        userInfo.setObjectType(AccountObjectType.TEACHER);
        userInfo.setIsStudent(false);
        userInfo.setTeacher(teacher);
        when(dataGsmOAuthClient.getUserInfo("dg-token")).thenReturn(userInfo);
    }

    private static void assertNameFixed(org.assertj.core.api.ThrowableAssert.ThrowingCallable call) {
        assertThatThrownBy(call).isInstanceOfSatisfying(AuthException.class, e -> {
            assertThat(e.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
            assertThat(e.getErrorCode()).isEqualTo(AuthErrorCode.TEACHER_CODE_NAME_FIXED);
        });
    }

    private static UserEntity givenTeacher(String email, String name, AdminRole adminRole) {
        UserEntity teacher = new UserEntity(email, name, null, Role.ADMIN);
        teacher.updateAdminAdditionalInfo(adminRole, name, null, false);
        return teacher;
    }

    private static AuthenticatedUser caller(Long userId, AdminRole adminRole) {
        return new AuthenticatedUser(userId, "t2@gsm.hs.kr", "정선생", null, Role.ADMIN, adminRole, null, false, null);
    }

    private static void assertTeacherCodeRoleForbidden(org.assertj.core.api.ThrowableAssert.ThrowingCallable call) {
        assertThatThrownBy(call).isInstanceOfSatisfying(AuthException.class, e -> {
            assertThat(e.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
            assertThat(e.getErrorCode()).isEqualTo(AuthErrorCode.TEACHER_CODE_ADMIN_ROLE_NOT_ALLOWED);
        });
    }

    private static void assertStatus(org.assertj.core.api.ThrowableAssert.ThrowingCallable call, HttpStatus status) {
        assertThatThrownBy(call)
                .isInstanceOf(ResponseStatusException.class)
                .extracting(e -> ((ResponseStatusException) e).getStatusCode())
                .isEqualTo(status);
    }
}
