package com.example.gifserverv2.domain.auth.service;

import com.example.gifserverv2.domain.auth.dto.response.OAuthSignInResponse;
import com.example.gifserverv2.domain.auth.entity.RefreshTokenRevokeReason;
import com.example.gifserverv2.domain.auth.exception.AuthErrorCode;
import com.example.gifserverv2.domain.auth.exception.AuthException;
import com.example.gifserverv2.domain.user.entity.AccountType;
import com.example.gifserverv2.domain.user.entity.AdminRole;
import com.example.gifserverv2.domain.user.entity.ClientRole;
import com.example.gifserverv2.domain.user.entity.Role;
import com.example.gifserverv2.domain.user.entity.UserEntity;
import com.example.gifserverv2.domain.user.repository.UserRepository;
import com.example.gifserverv2.domain.user.service.ExternalProfileService;
import com.example.gifserverv2.global.config.OAuthProperties;
import com.example.gifserverv2.global.security.JwtTokenProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.web.server.ResponseStatusException;
import team.themoment.datagsm.sdk.oauth.DataGsmOAuthClient;
import team.themoment.datagsm.sdk.oauth.exception.DataGsmException;
import team.themoment.datagsm.sdk.oauth.model.AccountObjectType;
import team.themoment.datagsm.sdk.oauth.model.AccountRole;
import team.themoment.datagsm.sdk.oauth.model.AccountStatus;
import team.themoment.datagsm.sdk.oauth.model.Student;
import team.themoment.datagsm.sdk.oauth.model.StudentRole;
import team.themoment.datagsm.sdk.oauth.model.Teacher;
import team.themoment.datagsm.sdk.oauth.model.TokenResponse;
import team.themoment.datagsm.sdk.oauth.model.UserInfo;

import java.net.SocketTimeoutException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AuthServiceTest {

    private static final String REDIRECT_URI = "https://admin.example.com/callback";
    private static final String TEACHER_EMAIL = "teacher@gsm.hs.kr";

    @Mock
    private DataGsmOAuthClient dataGsmOAuthClient;
    @Mock
    private UserRepository userRepository;
    @Mock
    private JwtTokenProvider jwtTokenProvider;
    @Mock
    private ExternalProfileService externalProfileService;
    @Mock
    private PlatformTransactionManager transactionManager;
    @Mock
    private RefreshTokenService refreshTokenService;

    private AuthService authService;
    private TokenResponse tokenResponse;

    @BeforeEach
    void setUp() {
        OAuthProperties oauthProperties = new OAuthProperties();
        oauthProperties.getDatagsm().setRedirectUris(List.of(REDIRECT_URI));
        authService = new AuthService(dataGsmOAuthClient, userRepository, jwtTokenProvider, oauthProperties,
                externalProfileService, transactionManager, refreshTokenService);

        tokenResponse = new TokenResponse();
        tokenResponse.setAccessToken("dg-token");
        tokenResponse.setScope("datagsm:account_read datagsm:student_read");
        when(dataGsmOAuthClient.exchangeCodeForToken("code", REDIRECT_URI, "verifier")).thenReturn(tokenResponse);
        when(jwtTokenProvider.createToken(any())).thenReturn("jwt");
        when(userRepository.save(any(UserEntity.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(externalProfileService.isProfileCompleted(any())).thenReturn(true);
    }

    @Test
    void DataGSM_로그인_응답의_profileCompleted는_외부_프로필_규칙으로_채운다() {
        givenUserInfo(studentInfo(2, 2101));
        when(userRepository.findByEmail("student@gsm.hs.kr")).thenReturn(Optional.empty());

        OAuthSignInResponse response = signIn();

        assertThat(response.profileCompleted()).isTrue();
        verify(externalProfileService).isProfileCompleted(any(UserEntity.class));
    }

    @Test
    void DataGSM_로그인은_이전_쿠키_토큰을_넘겨_refresh_token을_발급하고_accessToken_유효_시간을_담는다() {
        givenUserInfo(studentInfo(2, 2101));
        UserEntity existing = new UserEntity("student@gsm.hs.kr", "김학생", "2101", Role.USER, "2");
        ReflectionTestUtils.setField(existing, "id", 7L);
        when(userRepository.findByEmail("student@gsm.hs.kr")).thenReturn(Optional.of(existing));
        IssuedRefreshToken issued = new IssuedRefreshToken("refresh", 1_209_600L);
        when(refreshTokenService.issue(7L, "previous")).thenReturn(issued);
        when(jwtTokenProvider.getAccessTokenValiditySeconds()).thenReturn(3600L);

        SignInResult result = authService.signIn("code", REDIRECT_URI, "verifier", "previous");

        assertThat(result.refreshToken()).isEqualTo(issued);
        assertThat(result.response().accessTokenExpiresIn()).isEqualTo(3600L);
        assertThat(result.response().accessToken()).isEqualTo("jwt");
    }

    @Test
    void Google_로그인도_이전_쿠키_토큰을_넘겨_refresh_token을_발급한다() {
        UserEntity existing = new UserEntity("visitor@gmail.com", "방문객", null, Role.EXTERNAL);
        ReflectionTestUtils.setField(existing, "id", 8L);
        when(userRepository.findByEmail("visitor@gmail.com")).thenReturn(Optional.of(existing));
        IssuedRefreshToken issued = new IssuedRefreshToken("refresh", 1_209_600L);
        when(refreshTokenService.issue(8L, "previous")).thenReturn(issued);

        SignInResult result = authService.signInWithGoogle("google-token", googleInfo("visitor@gmail.com", "방문객"), "previous");

        assertThat(result.refreshToken()).isEqualTo(issued);
    }

    @Test
    void 프로필을_입력하지_않은_외부_사용자의_Google_로그인_응답은_profileCompleted가_false다() {
        when(userRepository.findByEmail("visitor@gmail.com")).thenReturn(Optional.empty());
        when(externalProfileService.isProfileCompleted(any())).thenReturn(false);

        OAuthSignInResponse response = googleSignIn(googleInfo("visitor@gmail.com", "방문객"));

        assertThat(response.role()).isEqualTo(Role.EXTERNAL.name());
        assertThat(response.profileCompleted()).isFalse();
    }

    @Test
    void 선생님은_teacher_이름과_ADMIN_권한으로_가입된다() {
        givenUserInfo(teacherInfo("김선생"));
        when(userRepository.findByEmail(TEACHER_EMAIL)).thenReturn(Optional.empty());

        OAuthSignInResponse response = signIn();

        assertThat(response.name()).isEqualTo("김선생");
        assertThat(response.role()).isEqualTo(Role.ADMIN.name());
        assertThat(response.accountType()).isEqualTo(AccountType.TEACHER.name());
        assertThat(response.studentNumber()).isNull();
    }

    @Test
    void 기존_Google_관리자는_이메일로_연결되고_관리자_부가정보가_유지된다() {
        UserEntity existing = new UserEntity(TEACHER_EMAIL, "구글이름", null, Role.ADMIN);
        existing.updateAdminAdditionalInfo(AdminRole.MAJOR_TEACHER, "구글이름", "1팀", true);
        givenUserInfo(teacherInfo("김선생"));
        when(userRepository.findByEmail(TEACHER_EMAIL)).thenReturn(Optional.of(existing));

        signIn();

        verify(userRepository, never()).save(any());
        assertThat(existing.getName()).isEqualTo("김선생");
        assertThat(existing.getRole()).isEqualTo(Role.ADMIN);
        assertThat(existing.getAdminRole()).isEqualTo(AdminRole.MAJOR_TEACHER);
        assertThat(existing.getAdminTeam()).isEqualTo("1팀");
        assertThat(existing.isGradeHead()).isTrue();
    }

    @Test
    void 관리자_테스트_이메일의_학생_계정은_선생님으로_가입된다() {
        ReflectionTestUtils.setField(authService, "adminEmails", List.of(" Student@GSM.hs.kr "));
        // 3학년이어도 차단하지 않는다
        givenUserInfo(studentInfo(3, 3101));
        when(userRepository.findByEmail("student@gsm.hs.kr")).thenReturn(Optional.empty());

        OAuthSignInResponse response = signIn();

        assertThat(response.name()).isEqualTo("김학생");
        assertThat(response.role()).isEqualTo(Role.ADMIN.name());
        assertThat(response.accountType()).isEqualTo(AccountType.TEACHER.name());
        assertThat(response.studentNumber()).isNull();
        assertThat(response.grade()).isNull();
        assertThat(response.adminRole()).isEqualTo("GENERAL_TEACHER");
    }

    @Test
    void 기존_학생_계정을_관리자_테스트_이메일로_등록하면_선생님으로_전환된다() {
        ReflectionTestUtils.setField(authService, "adminEmails", List.of("student@gsm.hs.kr"));
        UserEntity existing = new UserEntity("student@gsm.hs.kr", "김학생", "2101", Role.USER, "2");
        existing.updateClientAdditionalInfo(ClientRole.LEADER);
        givenUserInfo(studentInfo(2, 2101));
        when(userRepository.findByEmail("student@gsm.hs.kr")).thenReturn(Optional.of(existing));

        OAuthSignInResponse response = signIn();

        assertThat(response.role()).isEqualTo(Role.ADMIN.name());
        assertThat(existing.getEffectiveRole()).isEqualTo(Role.ADMIN);
        assertThat(existing.getClientRole()).isNull();
        assertThat(existing.getStudentNumber()).isNull();
    }

    @Test
    void 관리자_테스트_이메일이_아니면_학생은_그대로_USER다() {
        ReflectionTestUtils.setField(authService, "adminEmails", List.of("someone-else@gsm.hs.kr"));
        givenUserInfo(studentInfo(2, 2101));
        when(userRepository.findByEmail("student@gsm.hs.kr")).thenReturn(Optional.empty());

        assertThat(signIn().role()).isEqualTo(Role.USER.name());
    }

    @ParameterizedTest
    @CsvSource({
            "400, BAD_REQUEST, DATAGSM_AUTH_CODE_INVALID",
            "401, BAD_GATEWAY, DATAGSM_BAD_GATEWAY",
            "403, BAD_GATEWAY, DATAGSM_BAD_GATEWAY",
            "404, BAD_GATEWAY, DATAGSM_BAD_GATEWAY",
            "429, SERVICE_UNAVAILABLE, DATAGSM_UNAVAILABLE",
            "500, BAD_GATEWAY, DATAGSM_BAD_GATEWAY",
            "503, BAD_GATEWAY, DATAGSM_BAD_GATEWAY"
    })
    void 인가_코드_교환의_DataGSM_오류는_상태를_바꿔_응답한다(int dataGsmStatus, HttpStatus expected, AuthErrorCode code) {
        when(dataGsmOAuthClient.exchangeCodeForToken("code", REDIRECT_URI, "verifier"))
                .thenThrow(new DataGsmException("DataGSM error", dataGsmStatus));

        assertDataGsmFailure(expected, code);
    }

    @ParameterizedTest
    @CsvSource({
            "401, BAD_GATEWAY, DATAGSM_BAD_GATEWAY",
            "429, SERVICE_UNAVAILABLE, DATAGSM_UNAVAILABLE",
            "500, BAD_GATEWAY, DATAGSM_BAD_GATEWAY"
    })
    void 사용자_정보_조회의_DataGSM_오류는_상태를_바꿔_응답한다(int dataGsmStatus, HttpStatus expected, AuthErrorCode code) {
        when(dataGsmOAuthClient.getUserInfo("dg-token")).thenThrow(new DataGsmException("DataGSM error", dataGsmStatus));

        assertDataGsmFailure(expected, code);
    }

    @Test
    void 상태_코드_없는_DataGSM_연결_실패는_503() {
        when(dataGsmOAuthClient.exchangeCodeForToken("code", REDIRECT_URI, "verifier"))
                .thenThrow(new DataGsmException("timeout", new SocketTimeoutException()));

        assertDataGsmFailure(HttpStatus.SERVICE_UNAVAILABLE, AuthErrorCode.DATAGSM_UNAVAILABLE);
    }

    private void assertDataGsmFailure(HttpStatus expected, AuthErrorCode code) {
        assertThatThrownBy(this::signIn)
                .isInstanceOfSatisfying(AuthException.class, e -> {
                    assertThat(e.getStatusCode()).isEqualTo(expected);
                    assertThat(e.getErrorCode()).isEqualTo(code);
                });
        verify(refreshTokenService, never()).issue(any(), any());
    }

    @Test
    void 기동_정리는_관리자_테스트_이메일에서_빠진_학생_계정의_선생님_권한을_회수한다() {
        ReflectionTestUtils.setField(authService, "adminEmails", List.of("s24002@gsm.hs.kr"));
        UserEntity removed = adminTestAccount("s24001@gsm.hs.kr");
        when(userRepository.findAllWithAdminAccess()).thenReturn(List.of(removed));

        assertThat(authService.revokeRemovedAdminTestAccounts()).isEqualTo(1);

        assertThat(removed.getEffectiveRole()).isEqualTo(Role.USER);
        assertThat(removed.getAdminRole()).isNull();
        assertThat(removed.getAdminTeam()).isNull();
        assertThat(removed.isGradeHead()).isFalse();
        verify(refreshTokenService).revokeAll(removed.getId(), RefreshTokenRevokeReason.ROLE_REVOKED);
    }

    @Test
    void 관리자_테스트로_로그인한_3학년_계정은_기동_정리에서_USER가_되고_다시_로그인하면_외부_사용자가_된다() {
        ReflectionTestUtils.setField(authService, "adminEmails", List.of("s24001@gsm.hs.kr"));
        UserInfo info = studentInfo(3, 3101);
        info.setEmail("s24001@gsm.hs.kr");
        givenUserInfo(info);
        UserEntity existing = new UserEntity("s24001@gsm.hs.kr", "김학생", null, Role.EXTERNAL);
        when(userRepository.findByEmail("s24001@gsm.hs.kr")).thenReturn(Optional.of(existing));
        signIn();
        assertThat(existing.getEffectiveRole()).isEqualTo(Role.ADMIN);
        assertThat(existing.getGrade()).isNull();

        ReflectionTestUtils.setField(authService, "adminEmails", List.of("s24002@gsm.hs.kr"));
        when(userRepository.findAllWithAdminAccess()).thenReturn(List.of(existing));
        assertThat(authService.revokeRemovedAdminTestAccounts()).isEqualTo(1);

        assertThat(existing.getEffectiveRole()).isEqualTo(Role.USER);
        assertThat(existing.getAdminRole()).isNull();
        verify(refreshTokenService).revokeAll(existing.getId(), RefreshTokenRevokeReason.ROLE_REVOKED);

        assertThat(signIn().role()).isEqualTo(Role.EXTERNAL.name());
        assertThat(existing.getEffectiveRole()).isEqualTo(Role.EXTERNAL);
    }

    @Test
    void 기동_정리는_관리자_테스트_이메일에_남은_학생_계정을_건드리지_않는다() {
        ReflectionTestUtils.setField(authService, "adminEmails", List.of(" S24001@GSM.hs.kr "));
        UserEntity listed = adminTestAccount("s24001@gsm.hs.kr");
        when(userRepository.findAllWithAdminAccess()).thenReturn(List.of(listed));

        assertThat(authService.revokeRemovedAdminTestAccounts()).isZero();

        assertThat(listed.getEffectiveRole()).isEqualTo(Role.ADMIN);
        assertThat(listed.getAdminRole()).isEqualTo(AdminRole.GENERAL_TEACHER);
        verify(refreshTokenService, never()).revokeAll(any(), any());
    }

    @Test
    void 기동_정리는_선생님과_VOID_계정을_건드리지_않는다() {
        ReflectionTestUtils.setField(authService, "voidEmails", List.of("s24004@gsm.hs.kr"));
        UserEntity teacher = adminTestAccount(TEACHER_EMAIL);
        UserEntity voidStudent = new UserEntity("s24003@gsm.hs.kr", "보이드", null, Role.ADMIN);
        voidStudent.updateAdminAdditionalInfo(AdminRole.VOID, "보이드", null, false);
        UserEntity voidListed = adminTestAccount("s24004@gsm.hs.kr");
        when(userRepository.findAllWithAdminAccess()).thenReturn(List.of(teacher, voidStudent, voidListed));

        assertThat(authService.revokeRemovedAdminTestAccounts()).isZero();

        assertThat(teacher.getAdminRole()).isEqualTo(AdminRole.GENERAL_TEACHER);
        assertThat(voidStudent.getAdminRole()).isEqualTo(AdminRole.VOID);
        assertThat(voidListed.getAdminRole()).isEqualTo(AdminRole.GENERAL_TEACHER);
    }

    private static UserEntity adminTestAccount(String email) {
        UserEntity user = new UserEntity(email, "김학생", null, Role.ADMIN);
        user.updateAdminAdditionalInfo(AdminRole.GENERAL_TEACHER, "김학생", "1팀", true);
        return user;
    }

    @Test
    void 학생은_USER_권한으로_가입된다() {
        givenUserInfo(studentInfo(2, 2101));
        when(userRepository.findByEmail("student@gsm.hs.kr")).thenReturn(Optional.empty());

        OAuthSignInResponse response = signIn();

        assertThat(response.name()).isEqualTo("김학생");
        assertThat(response.role()).isEqualTo(Role.USER.name());
        assertThat(response.accountType()).isEqualTo(AccountType.STUDENT.name());
        assertThat(response.studentNumber()).isEqualTo("2101");
    }

    @Test
    void objectType이_TEACHER면_teacher_객체가_없어도_선생님으로_가입된다() {
        UserInfo userInfo = teacherInfo("김선생");
        userInfo.setTeacher(null);
        givenUserInfo(userInfo);
        when(userRepository.findByEmail(TEACHER_EMAIL)).thenReturn(Optional.empty());

        OAuthSignInResponse response = signIn();

        assertThat(response.name()).isEqualTo("teacher");
        assertThat(response.role()).isEqualTo(Role.ADMIN.name());
    }

    @Test
    void 연결_정보가_없는_DataGSM_관리자는_objectType이_null이어도_선생님으로_가입된다() {
        UserInfo userInfo = adminWithoutStudentInfo(AccountRole.ADMIN);
        userInfo.setObjectType(null);
        givenUserInfo(userInfo);
        when(userRepository.findByEmail(TEACHER_EMAIL)).thenReturn(Optional.empty());

        assertThat(signIn().role()).isEqualTo(Role.ADMIN.name());
    }

    @Test
    void 하위_호환_self_read_권한으로도_DataGSM_관리자가_선생님으로_가입된다() {
        tokenResponse.setScope("datagsm:self_read");
        givenUserInfo(adminWithoutStudentInfo(AccountRole.ADMIN));
        when(userRepository.findByEmail(TEACHER_EMAIL)).thenReturn(Optional.empty());

        assertThat(signIn().role()).isEqualTo(Role.ADMIN.name());
    }

    @Test
    void 학생_정보_조회_권한이_없으면_DataGSM_관리자여도_선생님이_되지_않고_400() {
        tokenResponse.setScope("datagsm:account_read");
        givenUserInfo(adminWithoutStudentInfo(AccountRole.ADMIN));

        assertSignInFails(HttpStatus.BAD_REQUEST);
    }

    @Test
    void 학생으로_가입된_계정은_DataGSM_관리자여도_선생님이_되지_않고_400() {
        UserEntity existing = new UserEntity(TEACHER_EMAIL, "김학생", "2101", Role.USER, "2");
        givenUserInfo(adminWithoutStudentInfo(AccountRole.ADMIN));
        when(userRepository.findByEmail(TEACHER_EMAIL)).thenReturn(Optional.of(existing));

        assertSignInFails(HttpStatus.BAD_REQUEST);

        assertThat(existing.getRole()).isEqualTo(Role.USER);
        assertThat(existing.getStudentNumber()).isEqualTo("2101");
    }

    @Test
    void DataGSM_관리자_역할의_학생은_학생_정보가_있으면_USER다() {
        UserInfo userInfo = studentInfo(2, 2101);
        userInfo.setRole(AccountRole.ADMIN);
        givenUserInfo(userInfo);
        when(userRepository.findByEmail("student@gsm.hs.kr")).thenReturn(Optional.empty());

        assertThat(signIn().role()).isEqualTo(Role.USER.name());
    }

    @Test
    void 선생님은_clientRole이_남아_있어도_관리자_권한으로_로그인된다() {
        UserEntity existing = new UserEntity(TEACHER_EMAIL, "김선생", null, Role.USER);
        existing.updateClientAdditionalInfo(ClientRole.MEMBER);
        givenUserInfo(teacherInfo("김선생"));
        when(userRepository.findByEmail(TEACHER_EMAIL)).thenReturn(Optional.of(existing));

        OAuthSignInResponse response = signIn();

        assertThat(response.accountType()).isEqualTo(AccountType.TEACHER.name());
        assertThat(existing.getEffectiveRole()).isEqualTo(Role.ADMIN);
        assertThat(existing.getClientRole()).isNull();
    }

    @Test
    void 학생_정보_없는_DataGSM_관리자는_objectType이_STUDENT여도_선생님으로_가입된다() {
        givenUserInfo(adminWithoutStudentInfo(AccountRole.ADMIN));
        when(userRepository.findByEmail(TEACHER_EMAIL)).thenReturn(Optional.empty());

        OAuthSignInResponse response = signIn();

        assertThat(response.name()).isEqualTo("teacher");
        assertThat(response.role()).isEqualTo(Role.ADMIN.name());
        assertThat(response.accountType()).isEqualTo(AccountType.TEACHER.name());
        assertThat(response.studentNumber()).isNull();
    }

    @Test
    void 학생_정보_없는_DataGSM_관리자는_기존_이름을_유지한다() {
        UserEntity existing = new UserEntity(TEACHER_EMAIL, "김선생", null, Role.ADMIN);
        givenUserInfo(adminWithoutStudentInfo(AccountRole.ROOT));
        when(userRepository.findByEmail(TEACHER_EMAIL)).thenReturn(Optional.of(existing));

        OAuthSignInResponse response = signIn();

        assertThat(response.name()).isEqualTo("김선생");
        assertThat(existing.getRole()).isEqualTo(Role.ADMIN);
    }

    @Test
    void objectType이_STUDENT여도_teacher_정보가_있으면_선생님으로_가입된다() {
        UserInfo userInfo = teacherInfo("김선생");
        userInfo.setObjectType(AccountObjectType.STUDENT);
        givenUserInfo(userInfo);
        when(userRepository.findByEmail(TEACHER_EMAIL)).thenReturn(Optional.empty());

        OAuthSignInResponse response = signIn();

        assertThat(response.name()).isEqualTo("김선생");
        assertThat(response.role()).isEqualTo(Role.ADMIN.name());
    }

    @Test
    void 선생님_정보가_연결되지_않은_교직원_계정은_role이_USER여도_선생님으로_가입된다() {
        tokenResponse.setScope("datagsm:self_read");
        givenUserInfo(adminWithoutStudentInfo(AccountRole.USER));
        when(userRepository.findByEmail(TEACHER_EMAIL)).thenReturn(Optional.empty());

        OAuthSignInResponse response = signIn();

        assertThat(response.role()).isEqualTo(Role.ADMIN.name());
        assertThat(response.accountType()).isEqualTo(AccountType.TEACHER.name());
        assertThat(response.adminRole()).isEqualTo("GENERAL_TEACHER");
    }

    @ParameterizedTest
    @ValueSource(strings = {"s24001@gsm.hs.kr", "S24001@GSM.HS.KR", "S24001@gsm.hs.kr", " s24001@gsm.hs.kr ", "s1203@gsm.hs.kr",
            "teacher@gmail.com", "teacher@gsm.hs.kr.evil.com", "teacher@evil-gsm.hs.kr", "a@gmail.com@gsm.hs.kr"})
    void 학생_정보_없는_학생_이메일과_교외_이메일은_400(String email) {
        UserInfo userInfo = adminWithoutStudentInfo(AccountRole.USER);
        userInfo.setEmail(email);
        givenUserInfo(userInfo);

        assertSignInFails(HttpStatus.BAD_REQUEST);
    }

    @Test
    void 학생_정보_조회_권한이_없으면_교직원_이메일이어도_400() {
        tokenResponse.setScope("datagsm:account_read");
        givenUserInfo(adminWithoutStudentInfo(AccountRole.USER));

        assertSignInFails(HttpStatus.BAD_REQUEST);
    }

    @Test
    void 학생으로_가입된_계정은_교직원_이메일이어도_400() {
        givenUserInfo(adminWithoutStudentInfo(AccountRole.USER));
        when(userRepository.findByEmail(TEACHER_EMAIL))
                .thenReturn(Optional.of(new UserEntity(TEACHER_EMAIL, "김학생", "2101", Role.USER, "2")));

        assertSignInFails(HttpStatus.BAD_REQUEST);
    }

    @Test
    void 교직원_이메일이어도_학생_정보가_있으면_USER다() {
        UserInfo userInfo = studentInfo(2, 2101);
        userInfo.setEmail(TEACHER_EMAIL);
        givenUserInfo(userInfo);
        when(userRepository.findByEmail(TEACHER_EMAIL)).thenReturn(Optional.empty());

        assertThat(signIn().role()).isEqualTo(Role.USER.name());
    }

    @Test
    void objectType이_null인_교직원_이메일_계정은_403() {
        UserInfo userInfo = adminWithoutStudentInfo(AccountRole.USER);
        userInfo.setObjectType(null);
        givenUserInfo(userInfo);

        assertSignInFails(HttpStatus.FORBIDDEN);
    }

    @Test
    void 교직원_이메일이어도_승인_대기면_403() {
        UserInfo userInfo = adminWithoutStudentInfo(AccountRole.USER);
        userInfo.setStatus(AccountStatus.PENDING);
        givenUserInfo(userInfo);

        assertSignInFails(HttpStatus.FORBIDDEN);
    }

    @Test
    void 선생님_이름이_비어_있으면_400() {
        givenUserInfo(teacherInfo(" "));

        assertSignInFails(HttpStatus.BAD_REQUEST);
    }

    @Test
    void 사용자_저장_트랜잭션은_DataGSM_호출이_끝난_뒤에_시작한다() {
        givenUserInfo(teacherInfo("김선생"));
        when(userRepository.findByEmail(TEACHER_EMAIL)).thenReturn(Optional.empty());

        signIn();

        InOrder inOrder = inOrder(dataGsmOAuthClient, transactionManager);
        inOrder.verify(dataGsmOAuthClient).exchangeCodeForToken("code", REDIRECT_URI, "verifier");
        inOrder.verify(dataGsmOAuthClient).getUserInfo("dg-token");
        inOrder.verify(transactionManager).getTransaction(any());
    }

    @Test
    void 로그인이_거부되면_트랜잭션을_시작하지_않는다() {
        UserInfo userInfo = teacherInfo("김선생");
        userInfo.setStatus(AccountStatus.PENDING);
        givenUserInfo(userInfo);

        assertSignInFails(HttpStatus.FORBIDDEN);

        verify(transactionManager, never()).getTransaction(any());
    }

    @Test
    void 승인_대기_계정은_403() {
        UserInfo userInfo = teacherInfo("김선생");
        userInfo.setStatus(AccountStatus.PENDING);
        givenUserInfo(userInfo);

        assertSignInFails(HttpStatus.FORBIDDEN);
    }

    @Test
    void 상태를_알_수_없는_계정은_403() {
        UserInfo userInfo = teacherInfo("김선생");
        userInfo.setStatus(null);
        givenUserInfo(userInfo);

        assertSignInFails(HttpStatus.FORBIDDEN);
    }

    @Test
    void 계정_유형이_없으면_관리자가_되지_않고_403() {
        UserInfo userInfo = new UserInfo();
        userInfo.setEmail("unknown@gsm.hs.kr");
        userInfo.setStatus(AccountStatus.ACTIVE);
        userInfo.setIsStudent(false);
        givenUserInfo(userInfo);

        assertSignInFails(HttpStatus.FORBIDDEN);
    }

    @Test
    void 삼학년_학생은_학번_없는_외부_사용자로_가입된다() {
        givenUserInfo(studentInfo(3, 3101, StudentRole.STUDENT_COUNCIL));
        when(userRepository.findByEmail("student@gsm.hs.kr")).thenReturn(Optional.empty());

        OAuthSignInResponse response = signIn();

        assertThat(response.role()).isEqualTo(Role.EXTERNAL.name());
        assertThat(response.accountType()).isEqualTo(AccountType.EXTERNAL.name());
        assertThat(response.name()).isEqualTo("김학생");
        assertThat(response.studentNumber()).isNull();
        assertThat(response.grade()).isNull();
        assertThat(response.studentCouncil()).isFalse();
    }

    @Test
    void 삼학년이_된_기존_학생_계정은_학번을_유지한_채_외부_사용자로_전환된다() {
        UserEntity existing = new UserEntity("student@gsm.hs.kr", "김학생", "2101", Role.USER, "2");
        existing.updateClientAdditionalInfo(ClientRole.LEADER);
        existing.updateStudentCouncil(true);
        givenUserInfo(studentInfo(3, 3101, StudentRole.STUDENT_COUNCIL));
        when(userRepository.findByEmail("student@gsm.hs.kr")).thenReturn(Optional.of(existing));

        OAuthSignInResponse response = signIn();

        assertThat(response.role()).isEqualTo(Role.EXTERNAL.name());
        assertThat(existing.getEffectiveRole()).isEqualTo(Role.EXTERNAL);
        assertThat(existing.getClientRole()).isNull();
        assertThat(existing.isStudentCouncil()).isFalse();
        assertThat(existing.getStudentNumber()).isEqualTo("2101");
        assertThat(existing.getGrade()).isEqualTo("2");
    }

    @Test
    void 삼학년_학생_계정에_남은_관리자_권한은_회수한다() {
        UserEntity existing = new UserEntity("student@gsm.hs.kr", "김학생", "2101", Role.ADMIN, "2");
        existing.updateAdminAdditionalInfo(AdminRole.GENERAL_TEACHER, "김학생", "1팀", true);
        givenUserInfo(studentInfo(3, 3101));
        when(userRepository.findByEmail("student@gsm.hs.kr")).thenReturn(Optional.of(existing));

        signIn();

        assertThat(existing.getEffectiveRole()).isEqualTo(Role.EXTERNAL);
        assertThat(existing.getAdminRole()).isNull();
        assertThat(existing.isGradeHead()).isFalse();
    }

    @Test
    void VOID_이메일인_삼학년은_VOID_관리자로_로그인된다() {
        ReflectionTestUtils.setField(authService, "voidEmails", List.of("student@gsm.hs.kr"));
        givenUserInfo(studentInfo(3, 3101));
        when(userRepository.findByEmail("student@gsm.hs.kr")).thenReturn(Optional.empty());

        OAuthSignInResponse response = signIn();

        assertThat(response.role()).isEqualTo(Role.ADMIN.name());
        assertThat(response.adminRole()).isEqualTo(AdminRole.VOID.name());
    }

    @Test
    void DataGSM_학생회_학생은_학생회로_가입되고_토큰에_실린다() {
        givenUserInfo(studentInfo(2, 2101, StudentRole.STUDENT_COUNCIL));
        when(userRepository.findByEmail("student@gsm.hs.kr")).thenReturn(Optional.empty());

        OAuthSignInResponse response = signIn();

        assertThat(response.role()).isEqualTo(Role.USER.name());
        assertThat(tokenUser().isStudentCouncil()).isTrue();
    }

    @Test
    void 학생회가_해제되면_다음_로그인에서_해제된다() {
        UserEntity existing = new UserEntity("student@gsm.hs.kr", "김학생", "2101", Role.USER, "2");
        existing.updateStudentCouncil(true);
        givenUserInfo(studentInfo(2, 2101, StudentRole.GENERAL_STUDENT));
        when(userRepository.findByEmail("student@gsm.hs.kr")).thenReturn(Optional.of(existing));

        signIn();

        assertThat(existing.isStudentCouncil()).isFalse();
    }

    @Test
    void 기존_학생이_학생회가_되면_다음_로그인에서_부여된다() {
        UserEntity existing = new UserEntity("student@gsm.hs.kr", "김학생", "2101", Role.USER, "2");
        existing.updateClientAdditionalInfo(ClientRole.LEADER);
        givenUserInfo(studentInfo(2, 2101, StudentRole.STUDENT_COUNCIL));
        when(userRepository.findByEmail("student@gsm.hs.kr")).thenReturn(Optional.of(existing));

        signIn();

        assertThat(existing.isStudentCouncil()).isTrue();
        assertThat(existing.getClientRole()).isEqualTo(ClientRole.LEADER);
        assertThat(existing.getEffectiveRole()).isEqualTo(Role.USER);
    }

    @Test
    void 학생_역할이_없으면_학생회가_아니다() {
        UserEntity existing = new UserEntity("student@gsm.hs.kr", "김학생", "2101", Role.USER, "2");
        existing.updateStudentCouncil(true);
        givenUserInfo(studentInfo(2, 2101, null));
        when(userRepository.findByEmail("student@gsm.hs.kr")).thenReturn(Optional.of(existing));

        signIn();

        assertThat(existing.isStudentCouncil()).isFalse();
    }

    @Test
    void 관리자_테스트_이메일의_학생회_학생은_학생회로_저장하지_않는다() {
        ReflectionTestUtils.setField(authService, "adminEmails", List.of("student@gsm.hs.kr"));
        UserEntity existing = new UserEntity("student@gsm.hs.kr", "김학생", "2101", Role.USER, "2");
        existing.updateStudentCouncil(true);
        givenUserInfo(studentInfo(2, 2101, StudentRole.STUDENT_COUNCIL));
        when(userRepository.findByEmail("student@gsm.hs.kr")).thenReturn(Optional.of(existing));

        signIn();

        assertThat(existing.getEffectiveRole()).isEqualTo(Role.ADMIN);
        assertThat(existing.isStudentCouncil()).isFalse();
    }

    @Test
    void VOID_이메일의_학생회_학생은_학생회로_저장하지_않는다() {
        ReflectionTestUtils.setField(authService, "voidEmails", List.of("student@gsm.hs.kr"));
        givenUserInfo(studentInfo(2, 2101, StudentRole.STUDENT_COUNCIL));
        when(userRepository.findByEmail("student@gsm.hs.kr")).thenReturn(Optional.empty());

        signIn();

        UserEntity saved = tokenUser();
        assertThat(saved.getAdminRole()).isEqualTo(AdminRole.VOID);
        assertThat(saved.isStudentCouncil()).isFalse();
    }

    @Test
    void 선생님_로그인은_남아_있던_학생회_값을_지운다() {
        UserEntity existing = new UserEntity(TEACHER_EMAIL, "김선생", null, Role.ADMIN);
        existing.updateAdminAdditionalInfo(AdminRole.GENERAL_TEACHER, "김선생", null, false);
        existing.updateStudentCouncil(true);
        givenUserInfo(teacherInfo("김선생"));
        when(userRepository.findByEmail(TEACHER_EMAIL)).thenReturn(Optional.of(existing));

        signIn();

        assertThat(existing.isStudentCouncil()).isFalse();
    }

    @Test
    void Google_로그인은_학생회_값을_건드리지_않는다() {
        UserEntity existing = new UserEntity("visitor@gmail.com", "방문객", null, Role.EXTERNAL);
        when(userRepository.findByEmail("visitor@gmail.com")).thenReturn(Optional.of(existing));

        googleSignIn(googleInfo("visitor@gmail.com", "방문객"));

        assertThat(existing.isStudentCouncil()).isFalse();
    }

    private UserEntity tokenUser() {
        ArgumentCaptor<UserEntity> captor = ArgumentCaptor.forClass(UserEntity.class);
        verify(jwtTokenProvider).createToken(captor.capture());
        return captor.getValue();
    }

    @Test
    void Google_신규_로그인은_EXTERNAL_권한으로_가입된다() {
        when(userRepository.findByEmail("visitor@gmail.com")).thenReturn(Optional.empty());

        OAuthSignInResponse response = googleSignIn(googleInfo("visitor@gmail.com", "방문객"));

        assertThat(response.role()).isEqualTo(Role.EXTERNAL.name());
        assertThat(response.accountType()).isEqualTo(AccountType.EXTERNAL.name());
        assertThat(response.name()).isEqualTo("방문객");
        assertThat(response.adminRole()).isNull();
        assertThat(response.studentNumber()).isNull();
    }

    @Test
    void Google_이름이_없으면_이메일_앞부분을_이름으로_쓴다() {
        when(userRepository.findByEmail("visitor@gmail.com")).thenReturn(Optional.empty());

        OAuthSignInResponse response = googleSignIn(googleInfo("visitor@gmail.com", null));

        assertThat(response.name()).isEqualTo("visitor");
    }

    @Test
    void Google_재로그인은_기존_외부_사용자를_재사용하고_수정한_이름을_유지한다() {
        UserEntity existing = new UserEntity("visitor@gmail.com", "직접바꾼이름", null, Role.EXTERNAL);
        when(userRepository.findByEmail("visitor@gmail.com")).thenReturn(Optional.of(existing));

        OAuthSignInResponse response = googleSignIn(googleInfo("visitor@gmail.com", "구글이름"));

        verify(userRepository, never()).save(any());
        assertThat(response.name()).isEqualTo("직접바꾼이름");
        assertThat(existing.getRole()).isEqualTo(Role.EXTERNAL);
    }

    @Test
    void Google_로그인은_관리자_계정을_변경하지_않고_403() {
        UserEntity admin = new UserEntity(TEACHER_EMAIL, "김선생", null, Role.ADMIN);
        admin.updateAdminAdditionalInfo(AdminRole.MASTER, "김선생", "1팀", true);
        when(userRepository.findByEmail(TEACHER_EMAIL)).thenReturn(Optional.of(admin));

        assertGoogleSignInForbidden(TEACHER_EMAIL);

        assertThat(admin.getRole()).isEqualTo(Role.ADMIN);
        assertThat(admin.getAdminRole()).isEqualTo(AdminRole.MASTER);
        assertThat(admin.getName()).isEqualTo("김선생");
    }

    @Test
    void Google_로그인은_학생_계정을_변경하지_않고_403() {
        UserEntity student = new UserEntity("student@gsm.hs.kr", "김학생", "2101", Role.USER, "2");
        when(userRepository.findByEmail("student@gsm.hs.kr")).thenReturn(Optional.of(student));

        assertGoogleSignInForbidden("student@gsm.hs.kr");

        assertThat(student.getRole()).isEqualTo(Role.USER);
        assertThat(student.getStudentNumber()).isEqualTo("2101");
    }

    @Test
    void VOID_이메일로_Google_로그인하면_관리자로_가입된다() {
        givenVoidEmail();
        when(userRepository.findByEmail("void@gmail.com")).thenReturn(Optional.empty());

        OAuthSignInResponse response = signInWithVerifiedGoogle("void@gmail.com", true);

        assertThat(response.role()).isEqualTo(Role.ADMIN.name());
        assertThat(response.accountType()).isEqualTo(AccountType.TEACHER.name());
        assertThat(response.adminRole()).isEqualTo(AdminRole.VOID.name());
        assertThat(response.name()).isEqualTo("보이드");
    }

    @Test
    void 외부_사용자였던_VOID_이메일은_Google_로그인하면_관리자로_전환되고_이름을_유지한다() {
        givenVoidEmail();
        UserEntity existing = new UserEntity("void@gmail.com", "직접바꾼이름", null, Role.EXTERNAL);
        when(userRepository.findByEmail("void@gmail.com")).thenReturn(Optional.of(existing));

        OAuthSignInResponse response = signInWithVerifiedGoogle("void@gmail.com", true);

        verify(userRepository, never()).save(any());
        assertThat(response.name()).isEqualTo("직접바꾼이름");
        assertThat(existing.getEffectiveRole()).isEqualTo(Role.ADMIN);
        assertThat(existing.getAdminRole()).isEqualTo(AdminRole.VOID);
    }

    @Test
    void 이미_관리자인_VOID_이메일은_Google로_다시_로그인할_수_있다() {
        givenVoidEmail();
        UserEntity existing = new UserEntity("void@gmail.com", "보이드", null, Role.ADMIN);
        existing.updateAdminAdditionalInfo(AdminRole.VOID, "보이드", "1팀", true);
        when(userRepository.findByEmail("void@gmail.com")).thenReturn(Optional.of(existing));

        OAuthSignInResponse response = signInWithVerifiedGoogle("void@gmail.com", true);

        assertThat(response.adminRole()).isEqualTo(AdminRole.VOID.name());
        assertThat(response.adminTeam()).isEqualTo("1팀");
        assertThat(response.gradeHead()).isTrue();
    }

    @Test
    void VOID_이메일은_대소문자와_공백을_구분하지_않고_문자열_인증값도_허용한다() {
        givenVoidEmail();
        when(userRepository.findByEmail("Void@Gmail.com")).thenReturn(Optional.empty());

        assertThat(signInWithVerifiedGoogle("Void@Gmail.com", "true").role()).isEqualTo(Role.ADMIN.name());
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"false"})
    void Google에서_인증되지_않은_VOID_이메일은_관리자로_가입되지_않고_403(String emailVerified) {
        givenVoidEmail();

        assertUnverifiedGoogleSignInForbidden("void@gmail.com", emailVerified);
        verify(userRepository, never()).save(any());
    }

    @Test
    void Google에서_인증되지_않은_VOID_이메일은_기존_관리자_계정으로_로그인할_수_없다() {
        givenVoidEmail();
        UserEntity existing = new UserEntity("void@gmail.com", "보이드", null, Role.ADMIN);
        existing.updateAdminAdditionalInfo(AdminRole.VOID, "보이드", null, false);
        when(userRepository.findByEmail("void@gmail.com")).thenReturn(Optional.of(existing));

        assertUnverifiedGoogleSignInForbidden("void@gmail.com", false);
    }

    @Test
    void Google에서_인증되지_않은_이메일은_기존_외부_사용자_계정으로_로그인할_수_없다() {
        UserEntity existing = new UserEntity("s24001@gsm.hs.kr", "김삼학년", "3101", Role.EXTERNAL);
        when(userRepository.findByEmail("s24001@gsm.hs.kr")).thenReturn(Optional.of(existing));

        assertUnverifiedGoogleSignInForbidden("s24001@gsm.hs.kr", false);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"false"})
    void Google에서_인증되지_않은_이메일로는_외부_사용자_계정을_만들_수_없다(String emailVerified) {
        assertUnverifiedGoogleSignInForbidden("s24001@gsm.hs.kr", emailVerified);
        verify(userRepository, never()).save(any());
    }

    @Test
    void VOID_목록에_없는_이메일은_인증되어도_EXTERNAL이다() {
        givenVoidEmail();
        when(userRepository.findByEmail("visitor@gmail.com")).thenReturn(Optional.empty());

        OAuthSignInResponse response = signInWithVerifiedGoogle("visitor@gmail.com", true);

        assertThat(response.role()).isEqualTo(Role.EXTERNAL.name());
        assertThat(response.adminRole()).isNull();
    }

    @Test
    void VOID_이메일이어도_학생_계정은_Google로_관리자가_되지_않고_403() {
        givenVoidEmail();
        UserEntity student = new UserEntity("void@gmail.com", "김학생", "2101", Role.USER, "2");
        when(userRepository.findByEmail("void@gmail.com")).thenReturn(Optional.of(student));

        assertThatThrownBy(() -> signInWithVerifiedGoogle("void@gmail.com", true))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN));
        assertThat(student.getEffectiveRole()).isEqualTo(Role.USER);
        assertThat(student.getAdminRole()).isNull();
    }

    @Test
    void 외부_사용자가_DataGSM으로_로그인하면_교내_권한으로_전환된다() {
        UserEntity external = new UserEntity(TEACHER_EMAIL, "구글이름", null, Role.EXTERNAL);
        givenUserInfo(teacherInfo("김선생"));
        when(userRepository.findByEmail(TEACHER_EMAIL)).thenReturn(Optional.of(external));

        OAuthSignInResponse response = signIn();

        assertThat(response.role()).isEqualTo(Role.ADMIN.name());
    }

    @Test
    void 관리자_테스트_이메일에서_빠진_학생은_다음_로그인에서_관리자_권한이_회수된다() {
        UserEntity existing = new UserEntity("student@gsm.hs.kr", "김학생", null, Role.ADMIN);
        existing.updateAdminAdditionalInfo(AdminRole.MASTER, "김학생", "1팀", true);
        givenUserInfo(studentInfo(2, 2101));
        when(userRepository.findByEmail("student@gsm.hs.kr")).thenReturn(Optional.of(existing));

        OAuthSignInResponse response = signIn();

        assertThat(response.role()).isEqualTo(Role.USER.name());
        assertThat(response.adminRole()).isNull();
        assertThat(existing.getEffectiveRole()).isEqualTo(Role.USER);
        assertThat(existing.getAdminRole()).isNull();
        assertThat(existing.getAdminTeam()).isNull();
        assertThat(existing.isGradeHead()).isFalse();
        verify(jwtTokenProvider).createToken(argThat(user -> user.getAdminRole() == null));
    }

    @Test
    void VOID_이메일에서_빠진_학생은_다음_로그인에서_VOID가_회수된다() {
        UserEntity existing = new UserEntity("student@gsm.hs.kr", "김학생", "2101", Role.USER, "2");
        existing.updateAdminAdditionalInfo(AdminRole.VOID, "김학생", null, false);
        givenUserInfo(studentInfo(2, 2101));
        when(userRepository.findByEmail("student@gsm.hs.kr")).thenReturn(Optional.of(existing));

        OAuthSignInResponse response = signIn();

        assertThat(response.adminRole()).isNull();
        assertThat(existing.getEffectiveRole()).isEqualTo(Role.USER);
    }

    @Test
    void VOID_이메일에_남아_있는_학생은_VOID가_유지된다() {
        ReflectionTestUtils.setField(authService, "voidEmails", List.of("student@gsm.hs.kr"));
        UserEntity existing = new UserEntity("student@gsm.hs.kr", "김학생", "2101", Role.USER, "2");
        existing.updateAdminAdditionalInfo(AdminRole.VOID, "김학생", null, false);
        givenUserInfo(studentInfo(2, 2101));
        when(userRepository.findByEmail("student@gsm.hs.kr")).thenReturn(Optional.of(existing));

        assertThat(signIn().adminRole()).isEqualTo(AdminRole.VOID.name());
    }

    @Test
    void VOID_이메일에서_빠진_선생님은_VOID만_회수되고_ADMIN으로_남는다() {
        UserEntity existing = new UserEntity(TEACHER_EMAIL, "김선생", null, Role.ADMIN);
        existing.updateAdminAdditionalInfo(AdminRole.VOID, "김선생", null, false);
        givenUserInfo(teacherInfo("김선생"));
        when(userRepository.findByEmail(TEACHER_EMAIL)).thenReturn(Optional.of(existing));

        OAuthSignInResponse response = signIn();

        assertThat(response.role()).isEqualTo(Role.ADMIN.name());
        assertThat(response.adminRole()).isEqualTo("GENERAL_TEACHER");
        assertThat(existing.getEffectiveRole()).isEqualTo(Role.ADMIN);
    }

    @Test
    void VOID_이메일에서_빠진_교외_Google_계정은_외부_사용자로_돌아간다() {
        UserEntity existing = new UserEntity("void@gmail.com", "보이드", null, Role.ADMIN);
        existing.updateAdminAdditionalInfo(AdminRole.VOID, "보이드", "1팀", true);
        when(userRepository.findByEmail("void@gmail.com")).thenReturn(Optional.of(existing));

        OAuthSignInResponse response = signInWithVerifiedGoogle("void@gmail.com", true);

        assertThat(response.role()).isEqualTo(Role.EXTERNAL.name());
        assertThat(response.adminRole()).isNull();
        assertThat(existing.getEffectiveRole()).isEqualTo(Role.EXTERNAL);
    }

    @Test
    void VOID_권한이_남은_교내_계정은_Google로_로그인해도_외부_사용자가_되지_않고_403() {
        UserEntity existing = new UserEntity("student@gsm.hs.kr", "김학생", "2101", Role.USER, "2");
        existing.updateAdminAdditionalInfo(AdminRole.VOID, "김학생", null, false);
        when(userRepository.findByEmail("student@gsm.hs.kr")).thenReturn(Optional.of(existing));

        assertGoogleSignInForbidden("student@gsm.hs.kr");

        assertThat(existing.getRole()).isNotEqualTo(Role.EXTERNAL);
    }

    @Test
    void 선생님_첫_로그인은_같은_이름의_인증번호_계정_하나를_실제_이메일로_이어_쓴다() {
        givenUserInfo(teacherInfo("김선생"));
        when(userRepository.findByEmail(TEACHER_EMAIL)).thenReturn(Optional.empty());
        UserEntity synthetic = teacherCodeAccount(31L, "김선생", AdminRole.GENERAL_TEACHER);
        when(userRepository.findAllByNameForUpdate("김선생")).thenReturn(List.of(synthetic));

        OAuthSignInResponse response = signIn();

        assertThat(response.userId()).isEqualTo(31L);
        assertThat(synthetic.getEmail()).isEqualTo(TEACHER_EMAIL);
        assertThat(synthetic.getAdminRole()).isEqualTo(AdminRole.GENERAL_TEACHER);
        verify(userRepository, never()).save(any());
    }

    @Test
    void 이어_쓸_후보는_정규화한_이름으로_잠금_조회한다() {
        givenUserInfo(teacherInfo(" 김  선생 "));
        when(userRepository.findByEmail(TEACHER_EMAIL)).thenReturn(Optional.empty());

        signIn();

        verify(userRepository).findAllByNameForUpdate("김 선생");
    }

    @Test
    void 같은_이름의_인증번호_계정이_둘이면_이어_쓰지_않고_새_계정을_만든다() {
        givenUserInfo(teacherInfo("김선생"));
        when(userRepository.findByEmail(TEACHER_EMAIL)).thenReturn(Optional.empty());
        UserEntity a = teacherCodeAccount(32L, "김선생", null);
        UserEntity b = teacherCodeAccount(33L, "김선생", AdminRole.MAJOR_TEACHER);
        ReflectionTestUtils.setField(b, "email", TeacherCodeEmail.of("다른이름"));
        when(userRepository.findAllByNameForUpdate("김선생")).thenReturn(List.of(a, b));

        signIn();

        verify(userRepository).save(argThat(user -> TEACHER_EMAIL.equals(user.getEmail())));
        assertThat(a.getEmail()).isEqualTo(TeacherCodeEmail.of("김선생"));
        assertThat(b.getEmail()).isEqualTo(TeacherCodeEmail.of("다른이름"));
    }

    @Test
    void 실제_이메일_계정이나_MASTER_합성_계정은_이어_쓰지_않는다() {
        givenUserInfo(teacherInfo("김선생"));
        when(userRepository.findByEmail(TEACHER_EMAIL)).thenReturn(Optional.empty());
        UserEntity real = new UserEntity("other@gsm.hs.kr", "김선생", null, Role.ADMIN);
        UserEntity master = teacherCodeAccount(34L, "김선생", AdminRole.MASTER);
        when(userRepository.findAllByNameForUpdate("김선생")).thenReturn(List.of(real, master));

        signIn();

        verify(userRepository).save(argThat(user -> TEACHER_EMAIL.equals(user.getEmail())));
        assertThat(real.getEmail()).isEqualTo("other@gsm.hs.kr");
        assertThat(master.getEmail()).isEqualTo(TeacherCodeEmail.of("김선생"));
    }

    @Test
    void 이메일로_찾은_기존_계정이_있으면_후보를_찾지_않는다() {
        givenUserInfo(teacherInfo("김선생"));
        when(userRepository.findByEmail(TEACHER_EMAIL))
                .thenReturn(Optional.of(new UserEntity(TEACHER_EMAIL, "김선생", null, Role.ADMIN)));

        signIn();

        verify(userRepository, never()).findAllByNameForUpdate(any());
    }

    @Test
    void 학생과_VOID_이메일은_인증번호_계정을_이어_쓰지_않는다() {
        givenUserInfo(studentInfo(2, 2101));
        when(userRepository.findByEmail("student@gsm.hs.kr")).thenReturn(Optional.empty());
        signIn();
        verify(userRepository, never()).findAllByNameForUpdate(any());

        ReflectionTestUtils.setField(authService, "voidEmails", List.of(TEACHER_EMAIL));
        givenUserInfo(teacherInfo("김선생"));
        when(userRepository.findByEmail(TEACHER_EMAIL)).thenReturn(Optional.empty());
        signIn();
        verify(userRepository, never()).findAllByNameForUpdate(any());
    }

    private static UserEntity teacherCodeAccount(Long id, String name, AdminRole adminRole) {
        UserEntity user = new UserEntity(TeacherCodeEmail.of(name), name, null, Role.ADMIN);
        if (adminRole != null) {
            user.updateAdminAdditionalInfo(adminRole, name, null, false);
        }
        user.markTeacherCodeLinked();
        ReflectionTestUtils.setField(user, "id", id);
        return user;
    }

    private void givenVoidEmail() {
        ReflectionTestUtils.setField(authService, "voidEmails", List.of("", " VOID@gmail.com "));
    }

    private OAuthSignInResponse signInWithVerifiedGoogle(String email, Object emailVerified) {
        Map<String, Object> info = googleInfo(email, "보이드");
        info.put("email_verified", emailVerified);
        return googleSignIn(info);
    }

    private void assertGoogleSignInForbidden(String email) {
        assertThatThrownBy(() -> googleSignIn(googleInfo(email, "구글이름")))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN));
        verify(jwtTokenProvider, never()).createToken(any());
        verify(refreshTokenService, never()).issue(any(), any());
    }

    private void assertUnverifiedGoogleSignInForbidden(String email, Object emailVerified) {
        assertThatThrownBy(() -> signInWithVerifiedGoogle(email, emailVerified))
                .isInstanceOfSatisfying(AuthException.class, e -> {
                    assertThat(e.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(e.getErrorCode()).isEqualTo(AuthErrorCode.GOOGLE_EMAIL_NOT_VERIFIED);
                });
        verify(jwtTokenProvider, never()).createToken(any());
        verify(refreshTokenService, never()).issue(any(), any());
    }

    private Map<String, Object> googleInfo(String email, String name) {
        Map<String, Object> info = new HashMap<>();
        info.put("email", email);
        info.put("name", name);
        info.put("email_verified", true);
        return info;
    }

    private OAuthSignInResponse signIn() {
        return authService.signIn("code", REDIRECT_URI, "verifier", null).response();
    }

    private OAuthSignInResponse googleSignIn(Map<String, ?> info) {
        return authService.signInWithGoogle("google-token", info, null).response();
    }

    private void assertSignInFails(HttpStatus status) {
        assertThatThrownBy(this::signIn)
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(status));
        verify(jwtTokenProvider, never()).createToken(any());
        verify(userRepository, never()).save(any());
        verify(refreshTokenService, never()).issue(any(), any());
    }

    private void givenUserInfo(UserInfo userInfo) {
        when(dataGsmOAuthClient.getUserInfo("dg-token")).thenReturn(userInfo);
    }

    private UserInfo teacherInfo(String name) {
        Teacher teacher = new Teacher();
        teacher.setName(name);
        teacher.setEmail(TEACHER_EMAIL);

        UserInfo userInfo = new UserInfo();
        userInfo.setEmail(TEACHER_EMAIL);
        userInfo.setStatus(AccountStatus.ACTIVE);
        userInfo.setObjectType(AccountObjectType.TEACHER);
        userInfo.setIsStudent(false);
        userInfo.setTeacher(teacher);
        return userInfo;
    }

    private UserInfo adminWithoutStudentInfo(AccountRole role) {
        UserInfo userInfo = new UserInfo();
        userInfo.setEmail(TEACHER_EMAIL);
        userInfo.setStatus(AccountStatus.ACTIVE);
        userInfo.setObjectType(AccountObjectType.STUDENT);
        userInfo.setRole(role);
        userInfo.setIsStudent(false);
        return userInfo;
    }

    private UserInfo studentInfo(int grade, int studentNumber, StudentRole role) {
        UserInfo userInfo = studentInfo(grade, studentNumber);
        userInfo.getStudent().setRole(role);
        return userInfo;
    }

    private UserInfo studentInfo(int grade, int studentNumber) {
        Student student = new Student();
        student.setName("김학생");
        student.setGrade(grade);
        student.setStudentNumber(studentNumber);

        UserInfo userInfo = new UserInfo();
        userInfo.setEmail("student@gsm.hs.kr");
        userInfo.setStatus(AccountStatus.ACTIVE);
        userInfo.setObjectType(AccountObjectType.STUDENT);
        userInfo.setIsStudent(true);
        userInfo.setStudent(student);
        return userInfo;
    }
}
