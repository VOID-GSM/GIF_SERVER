package com.example.gifserverv2.domain.auth.service;

import com.example.gifserverv2.domain.auth.dto.response.OAuthSignInResponse;
import com.example.gifserverv2.domain.auth.exception.AuthErrorCode;
import com.example.gifserverv2.domain.auth.exception.AuthException;
import com.example.gifserverv2.domain.user.entity.AccountType;
import com.example.gifserverv2.domain.user.entity.AdminRole;
import com.example.gifserverv2.domain.user.entity.ClientRole;
import com.example.gifserverv2.domain.user.entity.Role;
import com.example.gifserverv2.domain.user.entity.UserEntity;
import com.example.gifserverv2.domain.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.web.server.ResponseStatusException;

import java.text.Normalizer;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class TeacherCodeSignInServiceTest {

    private static final String CODE = "gif-teacher-2026";
    private static final String IP = "10.0.0.1";
    private static final String NAME = "김선생";

    @Mock
    private UserRepository userRepository;
    @Mock
    private AuthService authService;
    @Mock
    private TeacherCodeAttemptGuard attemptGuard;
    @Mock
    private PlatformTransactionManager transactionManager;
    @Mock
    private TransactionStatus transactionStatus;

    private TeacherCodeSignInService service;

    @BeforeEach
    void setUp() {
        service = new TeacherCodeSignInService(userRepository, authService, attemptGuard, transactionManager);
        ReflectionTestUtils.setField(service, "teacherAccessCode", CODE);
        when(transactionManager.getTransaction(any())).thenReturn(transactionStatus);
        when(attemptGuard.tryAcquire(any(), any())).thenReturn(true);
        when(authService.issueSignIn(any(UserEntity.class), any()))
                .thenAnswer(invocation -> fakeSignIn(invocation.getArgument(0)));
        when(userRepository.findAllByNameForUpdate(anyString())).thenReturn(List.of());
        when(userRepository.findByEmailForUpdate(anyString())).thenReturn(Optional.empty());
        when(userRepository.saveAndFlush(any(UserEntity.class))).thenAnswer(invocation -> {
            UserEntity user = invocation.getArgument(0);
            ReflectionTestUtils.setField(user, "id", 99L);
            return user;
        });
    }

    @Test
    void 설정값이_비어_있으면_403이고_guard와_repository를_부르지_않는다() {
        ReflectionTestUtils.setField(service, "teacherAccessCode", "");

        assertStatus(() -> service.signIn(CODE, NAME, IP, null), HttpStatus.FORBIDDEN);
        verifyNoInteractions(attemptGuard, userRepository, transactionManager);
    }

    @Test
    void 설정값이_공백뿐이면_403() {
        ReflectionTestUtils.setField(service, "teacherAccessCode", "   ");

        assertStatus(() -> service.signIn(CODE, NAME, IP, null), HttpStatus.FORBIDDEN);
        verifyNoInteractions(attemptGuard, userRepository, transactionManager);
    }

    @Test
    void 시도_한도에_걸리면_맞는_인증번호여도_429이고_되돌리지_않는다() {
        when(attemptGuard.tryAcquire(IP, NAME)).thenReturn(false);

        assertStatus(() -> service.signIn(CODE, NAME, IP, null), HttpStatus.TOO_MANY_REQUESTS);
        verify(attemptGuard, never()).release(any(), any());
        verifyNoInteractions(userRepository, authService, transactionManager);
    }

    @Test
    void 시도_한도에_걸리면_인증번호를_비교하기_전에_429다() {
        when(attemptGuard.tryAcquire(IP, NAME)).thenReturn(false);

        assertStatus(() -> service.signIn("wrong", NAME, IP, null), HttpStatus.TOO_MANY_REQUESTS);
        verify(attemptGuard, never()).release(any(), any());
    }

    @Test
    void 인증번호가_틀리면_400이고_예약한_시도를_되돌리지_않는다() {
        assertStatus(() -> service.signIn("wrong", NAME, IP, null), HttpStatus.BAD_REQUEST);
        verify(attemptGuard, times(1)).tryAcquire(IP, NAME);
        verify(attemptGuard, never()).release(any(), any());
        verifyNoInteractions(userRepository, authService, transactionManager);
    }

    @Test
    void 인증번호가_null이면_400이고_되돌리지_않는다() {
        assertStatus(() -> service.signIn(null, NAME, IP, null), HttpStatus.BAD_REQUEST);
        verify(attemptGuard, never()).release(any(), any());
        verifyNoInteractions(userRepository, transactionManager);
    }

    @Test
    void 인증번호_앞뒤_공백은_무시한다() {
        OAuthSignInResponse response = signIn("  " + CODE + "\t", NAME, IP, null);

        assertThat(response.accessToken()).isEqualTo("jwt");
        verify(attemptGuard).release(IP, NAME);
    }

    @Test
    void 설정값_앞뒤_공백도_무시한다() {
        ReflectionTestUtils.setField(service, "teacherAccessCode", " " + CODE + " ");

        assertThat(signIn(CODE, NAME, IP, null).accessToken()).isEqualTo("jwt");
    }

    @Test
    void 인증번호가_맞으면_정규화한_이름으로_예약하고_되돌린_뒤_트랜잭션을_연다() {
        service.signIn(CODE, "  김선생 ", IP, null);

        InOrder order = inOrder(attemptGuard, transactionManager, userRepository, authService);
        order.verify(attemptGuard).tryAcquire(IP, NAME);
        order.verify(attemptGuard).release(IP, NAME);
        order.verify(transactionManager).getTransaction(any());
        order.verify(userRepository).findAllByNameForUpdate(NAME);
        order.verify(authService).issueSignIn(any(UserEntity.class), isNull());
        order.verify(transactionManager).commit(transactionStatus);
    }

    @Test
    void 계정_해석이_거부되면_트랜잭션을_롤백한다() {
        when(userRepository.findAllByNameForUpdate(NAME))
                .thenReturn(List.of(user(30L, "m@gsm.hs.kr", NAME, Role.ADMIN, AdminRole.MASTER, null)));

        assertStatus(() -> service.signIn(CODE, NAME, IP, null), HttpStatus.FORBIDDEN);
        verify(transactionManager).rollback(transactionStatus);
        verify(transactionManager, never()).commit(any());
    }

    @Test
    void 이름이_비거나_너무_길면_시도_제한과_트랜잭션_전에_400() {
        assertStatus(() -> service.signIn(CODE, "   ", IP, null), HttpStatus.BAD_REQUEST);
        assertStatus(() -> service.signIn(CODE, null, IP, null), HttpStatus.BAD_REQUEST);
        assertStatus(() -> service.signIn(CODE, "가".repeat(51), IP, null), HttpStatus.BAD_REQUEST);

        verifyNoInteractions(attemptGuard, userRepository, transactionManager, authService);
    }

    @Test
    void 계정은_잠금_조회로_찾는다() {
        service.signIn(CODE, NAME, IP, null);

        verify(userRepository).findAllByNameForUpdate(NAME);
        verify(userRepository).findByEmailForUpdate(TeacherCodeEmail.of(NAME));
        verify(userRepository, never()).findByEmail(any());
    }

    @Test
    void 이름의_앞뒤_공백을_지우고_연속_공백을_하나로_합쳐_검색하고_생성한다() {
        OAuthSignInResponse response = signIn(CODE, "  김  선생 ", IP, null);

        verify(userRepository).findAllByNameForUpdate("김 선생");
        assertThat(response.name()).isEqualTo("김 선생");
        assertThat(response.email()).isEqualTo(TeacherCodeEmail.of("김 선생"));
    }

    @Test
    void NFD로_입력한_한글_이름도_NFC_이름_계정과_매칭된다() {
        UserEntity teacher = user(1L, "t@gsm.hs.kr", NAME, Role.ADMIN, AdminRole.MAJOR_TEACHER, null);
        when(userRepository.findAllByNameForUpdate(NAME)).thenReturn(List.of(teacher));
        String nfd = Normalizer.normalize(NAME, Normalizer.Form.NFD);
        assertThat(nfd).isNotEqualTo(NAME);

        OAuthSignInResponse response = signIn(CODE, nfd, IP, null);

        assertThat(response.userId()).isEqualTo(1L);
    }

    @Test
    void 유니코드_공백만으로_된_이름은_400() {
        assertStatus(() -> service.signIn(CODE, "　　", IP, null), HttpStatus.BAD_REQUEST);
        verifyNoInteractions(userRepository, attemptGuard, transactionManager);
    }

    @Test
    void 같은_이름의_전공교과_선생님_계정이_있으면_그_계정으로_로그인하고_바꾸지_않는다() {
        UserEntity teacher = user(1L, "t@gsm.hs.kr", NAME, Role.ADMIN, AdminRole.MAJOR_TEACHER, null);
        ReflectionTestUtils.setField(teacher, "adminTeam", "팀A");
        ReflectionTestUtils.setField(teacher, "gradeHead", true);
        when(userRepository.findAllByNameForUpdate(NAME)).thenReturn(List.of(teacher));

        OAuthSignInResponse response = signIn(CODE, NAME, IP, null);

        assertThat(response.userId()).isEqualTo(1L);
        assertThat(response.email()).isEqualTo("t@gsm.hs.kr");
        assertThat(response.adminRole()).isEqualTo("MAJOR_TEACHER");
        assertThat(response.adminTeam()).isEqualTo("팀A");
        assertThat(response.gradeHead()).isTrue();
        assertThat(response.accountType()).isEqualTo("TEACHER");
        assertThat(teacher.getName()).isEqualTo(NAME);
        assertThat(teacher.getRole()).isEqualTo(Role.ADMIN);
        assertThat(teacher.getAdminRole()).isEqualTo(AdminRole.MAJOR_TEACHER);
        verify(userRepository, never()).save(any());
        verify(userRepository, never()).saveAndFlush(any());
        verify(userRepository, never()).findByEmailForUpdate(any());
        verify(authService).issueSignIn(teacher, null);
        assertThat(teacher.isTeacherCodeLinked()).isTrue();
    }

    @Test
    void 역할이_없는_DataGSM_선생님_계정과_연결되고_기본_역할을_받는다() {
        UserEntity teacher = user(2L, "t@gsm.hs.kr", NAME, Role.ADMIN, null, null);
        when(userRepository.findAllByNameForUpdate(NAME)).thenReturn(List.of(teacher));

        OAuthSignInResponse response = signIn(CODE, NAME, IP, null);

        assertThat(response.userId()).isEqualTo(2L);
        assertThat(response.adminRole()).isEqualTo("GENERAL_TEACHER");
        assertThat(response.role()).isEqualTo("ADMIN");
        verify(userRepository, never()).saveAndFlush(any());
    }

    @Test
    void 같은_이름의_학생과_외부_계정은_무시하고_새_계정을_만든다() {
        UserEntity student = user(3L, "s24001@gsm.hs.kr", NAME, Role.USER, null, null);
        UserEntity external = user(4L, "ext@gmail.com", NAME, Role.EXTERNAL, null, null);
        when(userRepository.findAllByNameForUpdate(NAME)).thenReturn(List.of(student, external));

        OAuthSignInResponse response = signIn(CODE, NAME, IP, null);

        assertThat(response.userId()).isEqualTo(99L);
        verify(userRepository).saveAndFlush(any(UserEntity.class));
    }

    @Test
    void role이_ADMIN이어도_clientRole이_있는_계정은_무시한다() {
        UserEntity mixed = user(5L, "m@gsm.hs.kr", NAME, Role.ADMIN, null, ClientRole.LEADER);
        when(userRepository.findAllByNameForUpdate(NAME)).thenReturn(List.of(mixed));

        OAuthSignInResponse response = signIn(CODE, NAME, IP, null);

        assertThat(response.userId()).isEqualTo(99L);
    }

    @Test
    void 같은_이름의_MASTER_계정이_있으면_403() {
        when(userRepository.findAllByNameForUpdate(NAME))
                .thenReturn(List.of(user(6L, "m@gsm.hs.kr", NAME, Role.ADMIN, AdminRole.MASTER, null)));

        assertStatus(() -> service.signIn(CODE, NAME, IP, null), HttpStatus.FORBIDDEN);
        verify(userRepository, never()).saveAndFlush(any());
    }

    @Test
    void 같은_이름의_VOID_계정이_있으면_403() {
        when(userRepository.findAllByNameForUpdate(NAME))
                .thenReturn(List.of(user(7L, "v@gmail.com", NAME, Role.ADMIN, AdminRole.VOID, null)));

        assertStatus(() -> service.signIn(CODE, NAME, IP, null), HttpStatus.FORBIDDEN);
    }

    @Test
    void MASTER와_선생님_계정이_함께_있으면_차단이_우선한다() {
        when(userRepository.findAllByNameForUpdate(NAME)).thenReturn(List.of(
                user(8L, "t@gsm.hs.kr", NAME, Role.ADMIN, AdminRole.MAJOR_TEACHER, null),
                user(9L, "m@gsm.hs.kr", NAME, Role.ADMIN, AdminRole.MASTER, null)));

        assertStatus(() -> service.signIn(CODE, NAME, IP, null), HttpStatus.FORBIDDEN);
        verify(authService, never()).issueSignIn(any(), any());
    }

    @Test
    void 연결_대상이_두_개면_409() {
        when(userRepository.findAllByNameForUpdate(NAME)).thenReturn(List.of(
                user(10L, "a@gsm.hs.kr", NAME, Role.ADMIN, AdminRole.MAJOR_TEACHER, null),
                user(11L, "b@gsm.hs.kr", NAME, Role.ADMIN, null, null)));

        assertStatus(() -> service.signIn(CODE, NAME, IP, null), HttpStatus.CONFLICT);
        verify(authService, never()).issueSignIn(any(), any());
    }

    @Test
    void 합성_이메일로_찾은_계정의_이름이_다르면_넘기지_않고_403() {
        UserEntity renamed = user(12L, TeacherCodeEmail.of(NAME), "김철수", Role.ADMIN, AdminRole.GENERAL_TEACHER, null);
        when(userRepository.findByEmailForUpdate(TeacherCodeEmail.of(NAME))).thenReturn(Optional.of(renamed));

        assertThatThrownBy(() -> service.signIn(CODE, NAME, IP, null))
                .isInstanceOfSatisfying(AuthException.class, e -> {
                    assertThat(e.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(e.getErrorCode()).isEqualTo(AuthErrorCode.TEACHER_CODE_ACCOUNT_NOT_ALLOWED);
                });
        verify(userRepository, never()).saveAndFlush(any());
        verify(authService, never()).issueSignIn(any(), any());
        assertThat(renamed.isTeacherCodeLinked()).isFalse();
    }

    @Test
    void 합성_이메일로_찾은_계정의_이름이_같으면_그_계정으로_로그인한다() {
        UserEntity synthetic = user(15L, TeacherCodeEmail.of(NAME), NAME, Role.ADMIN, AdminRole.GENERAL_TEACHER, null);
        when(userRepository.findByEmailForUpdate(TeacherCodeEmail.of(NAME))).thenReturn(Optional.of(synthetic));

        assertThat(signIn(CODE, NAME, IP, null).userId()).isEqualTo(15L);
        verify(userRepository, never()).saveAndFlush(any());
    }

    @Test
    void 합성_이메일_계정이_MASTER면_403() {
        when(userRepository.findByEmailForUpdate(TeacherCodeEmail.of(NAME)))
                .thenReturn(Optional.of(user(13L, TeacherCodeEmail.of(NAME), "다른이름", Role.ADMIN, AdminRole.MASTER, null)));

        assertStatus(() -> service.signIn(CODE, NAME, IP, null), HttpStatus.FORBIDDEN);
        verify(userRepository, never()).saveAndFlush(any());
    }

    @Test
    void 합성_이메일_계정이_학생이면_403() {
        when(userRepository.findByEmailForUpdate(TeacherCodeEmail.of(NAME)))
                .thenReturn(Optional.of(user(14L, TeacherCodeEmail.of(NAME), "다른이름", Role.USER, null, null)));

        assertThatThrownBy(() -> service.signIn(CODE, NAME, IP, null))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> {
                    ResponseStatusException ex = (ResponseStatusException) e;
                    assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(ex.getReason()).isEqualTo("인증번호 로그인을 사용할 수 없는 계정입니다.");
                });
    }

    @Test
    void 일치하는_계정이_없으면_기본_역할의_선생님_계정을_만든다() {
        OAuthSignInResponse response = signIn(CODE, NAME, IP, null);

        ArgumentCaptor<UserEntity> captor = ArgumentCaptor.forClass(UserEntity.class);
        verify(userRepository).saveAndFlush(captor.capture());
        UserEntity created = captor.getValue();
        assertThat(created.getRole()).isEqualTo(Role.ADMIN);
        assertThat(created.getAdminRole()).isEqualTo(AdminRole.GENERAL_TEACHER);
        assertThat(created.getClientRole()).isNull();
        assertThat(created.getEmail()).isEqualTo(TeacherCodeEmail.of(NAME));
        assertThat(created.getName()).isEqualTo(NAME);
        assertThat(created.getStudentNumber()).isNull();
        assertThat(response.accountType()).isEqualTo("TEACHER");
        assertThat(response.adminRole()).isEqualTo("GENERAL_TEACHER");
        assertThat(response.returnTo()).isNull();
        assertThat(response.userId()).isEqualTo(99L);
    }

    @Test
    void 동시_첫_로그인으로_UNIQUE가_위반되면_409() {
        when(userRepository.saveAndFlush(any(UserEntity.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate email"));

        assertStatus(() -> service.signIn(CODE, NAME, IP, null), HttpStatus.CONFLICT);
        verify(authService, never()).issueSignIn(any(), any());
    }

    @Test
    void 합성_이메일은_결정적이고_형식이_고정된다() {
        assertThat(TeacherCodeEmail.of(NAME)).isEqualTo(TeacherCodeEmail.of(NAME));
        assertThat(TeacherCodeEmail.of(NAME)).isNotEqualTo(TeacherCodeEmail.of("김철수"));
        assertThat(TeacherCodeEmail.of(NAME)).matches("^teacher-code-[0-9a-f]{32}@teacher\\.gif\\.local$");
    }

    private static UserEntity user(Long id, String email, String name, Role role, AdminRole adminRole, ClientRole clientRole) {
        UserEntity user = new UserEntity(email, name, null, role);
        ReflectionTestUtils.setField(user, "id", id);
        ReflectionTestUtils.setField(user, "adminRole", adminRole);
        ReflectionTestUtils.setField(user, "clientRole", clientRole);
        return user;
    }

    @Test
    void NBSP만_있는_이름은_400() {
        assertStatus(() -> service.signIn(CODE, "\u00A0", IP, null), HttpStatus.BAD_REQUEST);
    }

    @Test
    void 이름_앞뒤의_NBSP는_지운다() {
        assertThat(UserEntity.normalizeName("\u00A0김선생\u00A0")).isEqualTo("김선생");
        assertThat(UserEntity.normalizeName("김\u00A0\u00A0선생")).isEqualTo("김 선생");
        assertThat(UserEntity.normalizeName(null)).isEmpty();
    }

    @Test
    void 정규화_후_50자를_넘으면_400이고_50자는_허용한다() {
        String nfd = java.text.Normalizer.normalize("가".repeat(50), java.text.Normalizer.Form.NFD);
        assertThat(nfd.length()).isGreaterThan(50);
        assertStatus(() -> service.signIn(CODE, "가".repeat(51), IP, null), HttpStatus.BAD_REQUEST);
        assertThat(signIn(CODE, "가".repeat(50), IP, null).name()).isEqualTo("가".repeat(50));
        assertThat(signIn(CODE, nfd, IP, null).name()).isEqualTo("가".repeat(50));
    }

    @Test
    void 이전_refresh_token을_issueSignIn에_넘기고_그_결과를_그대로_돌려준다() {
        UserEntity teacher = user(20L, "t@gsm.hs.kr", NAME, Role.ADMIN, AdminRole.MAJOR_TEACHER, null);
        when(userRepository.findAllByNameForUpdate(NAME)).thenReturn(List.of(teacher));
        SignInResult issued = fakeSignIn(teacher);
        when(authService.issueSignIn(teacher, "previous-refresh")).thenReturn(issued);

        SignInResult result = service.signIn(CODE, NAME, IP, "previous-refresh");

        assertThat(result).isSameAs(issued);
        verify(authService).issueSignIn(eq(teacher), eq("previous-refresh"));
    }

    @Test
    void 쿠키가_없으면_issueSignIn에_null을_넘긴다() {
        service.signIn(CODE, NAME, IP, null);

        verify(authService).issueSignIn(any(UserEntity.class), isNull());
    }

    @Test
    void 기존_DataGSM_선생님_계정으로_로그인하면_teacherCodeLinked가_표시된다() {
        UserEntity teacher = user(21L, "t@gsm.hs.kr", NAME, Role.ADMIN, AdminRole.GENERAL_TEACHER, null);
        assertThat(teacher.isTeacherCodeLinked()).isFalse();
        when(userRepository.findAllByNameForUpdate(NAME)).thenReturn(List.of(teacher));
        doAnswer(invocation -> {
            UserEntity signedIn = invocation.getArgument(0);
            assertThat(signedIn.isTeacherCodeLinked()).isTrue();
            return fakeSignIn(signedIn);
        }).when(authService).issueSignIn(any(UserEntity.class), any());

        service.signIn(CODE, NAME, IP, null);

        assertThat(teacher.isTeacherCodeLinked()).isTrue();
    }

    @Test
    void 새로_만든_합성_계정도_teacherCodeLinked가_표시된다() {
        service.signIn(CODE, NAME, IP, null);

        ArgumentCaptor<UserEntity> captor = ArgumentCaptor.forClass(UserEntity.class);
        verify(authService).issueSignIn(captor.capture(), any());
        assertThat(captor.getValue().isTeacherCodeLinked()).isTrue();
    }

    @Test
    void 로그인이_거부되면_기존_계정에_teacherCodeLinked를_남기지_않는다() {
        UserEntity a = user(22L, "a@gsm.hs.kr", NAME, Role.ADMIN, AdminRole.MAJOR_TEACHER, null);
        UserEntity b = user(23L, "b@gsm.hs.kr", NAME, Role.ADMIN, null, null);
        when(userRepository.findAllByNameForUpdate(NAME)).thenReturn(List.of(a, b));

        assertStatus(() -> service.signIn(CODE, NAME, IP, null), HttpStatus.CONFLICT);

        assertThat(a.isTeacherCodeLinked()).isFalse();
        assertThat(b.isTeacherCodeLinked()).isFalse();
    }

    private OAuthSignInResponse signIn(String code, String name, String ip, String previousRefreshToken) {
        return service.signIn(code, name, ip, previousRefreshToken).response();
    }

    private static SignInResult fakeSignIn(UserEntity user) {
        OAuthSignInResponse response = new OAuthSignInResponse("jwt", 3600L, user.getId(), user.getEmail(), user.getName(),
                user.getStudentNumber(), user.getGrade(), user.getRole().name(), AccountType.of(user).name(),
                user.getAdminRole() != null ? user.getAdminRole().name() : null, user.getAdminTeam(), user.isGradeHead(),
                user.isStudentCouncil(), user.getClientRole() != null ? user.getClientRole().name() : null, true, true, null);
        return new SignInResult(response, new IssuedRefreshToken("refresh", 1_209_600L));
    }

    private static void assertStatus(org.assertj.core.api.ThrowableAssert.ThrowingCallable call, HttpStatus status) {
        assertThatThrownBy(call)
                .isInstanceOf(ResponseStatusException.class)
                .extracting(e -> ((ResponseStatusException) e).getStatusCode())
                .isEqualTo(status);
    }
}
