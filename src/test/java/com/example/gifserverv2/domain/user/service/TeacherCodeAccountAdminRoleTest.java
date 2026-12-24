package com.example.gifserverv2.domain.user.service;

import com.example.gifserverv2.domain.auth.dto.request.AdminAdditionalInfoRequest;
import com.example.gifserverv2.domain.auth.dto.request.UpdateCurrentUserRequest;
import com.example.gifserverv2.domain.auth.exception.AuthErrorCode;
import com.example.gifserverv2.domain.auth.exception.AuthException;
import com.example.gifserverv2.domain.auth.service.AdditionalInfoService;
import com.example.gifserverv2.domain.auth.service.GithubOAuthClient;
import com.example.gifserverv2.domain.auth.service.TeacherCodeEmail;
import com.example.gifserverv2.domain.project.repository.ProjectMemberRepository;
import com.example.gifserverv2.domain.user.entity.AdminRole;
import com.example.gifserverv2.domain.user.entity.Role;
import com.example.gifserverv2.domain.user.entity.UserEntity;
import com.example.gifserverv2.domain.user.repository.UserRepository;
import com.example.gifserverv2.global.security.AuthenticatedUser;
import com.example.gifserverv2.global.security.JwtTokenProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class TeacherCodeAccountAdminRoleTest {

    private static final long USER_ID = 1L;

    @Mock UserRepository userRepository;
    @Mock GithubOAuthClient githubOAuthClient;
    @Mock ProjectMemberRepository projectMemberRepository;
    @Mock JwtTokenProvider jwtTokenProvider;
    @Mock ExternalProfileService externalProfileService;

    private UserService userService;
    private AdditionalInfoService additionalInfoService;

    @BeforeEach
    void setUp() {
        userService = new UserService(userRepository, githubOAuthClient, projectMemberRepository, jwtTokenProvider,
                externalProfileService);
        additionalInfoService = new AdditionalInfoService(userRepository);
        when(jwtTokenProvider.createToken(any())).thenReturn("jwt");
    }

    @ParameterizedTest
    @EnumSource(value = AdminRole.class, names = {"MASTER", "VOID"})
    void 연결된_합성_계정은_내_정보_수정으로_관리자_역할을_고를_수_없다(AdminRole target) {
        UserEntity user = givenTeacher(TeacherCodeEmail.of("김선생"), AdminRole.MAJOR_TEACHER, true);

        assertTeacherCodeRoleForbidden(() -> userService.updateCurrentUser(caller(user),
                new UpdateCurrentUserRequest(null, null, target, null, null)));
        assertThat(user.getAdminRole()).isEqualTo(AdminRole.MAJOR_TEACHER);
    }

    @ParameterizedTest
    @EnumSource(value = AdminRole.class, names = {"MASTER", "VOID"})
    void 연결된_DataGSM_계정은_내_정보_수정으로_관리자_역할을_고를_수_없다(AdminRole target) {
        UserEntity user = givenTeacher("teacher@gsm.hs.kr", AdminRole.MAJOR_TEACHER, true);

        assertTeacherCodeRoleForbidden(() -> userService.updateCurrentUser(caller(user),
                new UpdateCurrentUserRequest(null, null, target, null, null)));
        assertThat(user.getAdminRole()).isEqualTo(AdminRole.MAJOR_TEACHER);
    }

    @ParameterizedTest
    @EnumSource(value = AdminRole.class, names = {"MASTER", "VOID"})
    void 연결된_계정은_추가정보에서_관리자_역할을_고를_수_없다(AdminRole target) {
        UserEntity user = givenTeacher("teacher@gsm.hs.kr", null, true);

        assertTeacherCodeRoleForbidden(() -> additionalInfoService.updateAdminAdditionalInfo(USER_ID,
                new AdminAdditionalInfoRequest(target, "김선생", false)));
        assertThat(user.getAdminRole()).isNull();
    }

    @ParameterizedTest
    @EnumSource(value = AdminRole.class, names = {"MAJOR_TEACHER", "GENERAL_TEACHER"})
    void 연결된_계정도_교과_선생님_역할로는_바꿀_수_있다(AdminRole target) {
        UserEntity user = givenTeacher("teacher@gsm.hs.kr", AdminRole.MAJOR_TEACHER, true);

        userService.updateCurrentUser(caller(user), new UpdateCurrentUserRequest(null, null, target, null, null));

        assertThat(user.getAdminRole()).isEqualTo(target);
    }

    @Test
    void 연결된_계정이_이미_MASTER면_같은_역할을_다시_보내도_통과한다() {
        UserEntity user = givenTeacher("teacher@gsm.hs.kr", AdminRole.MASTER, true);

        userService.updateCurrentUser(caller(user), new UpdateCurrentUserRequest(null, null, AdminRole.MASTER, "1팀", null));
        additionalInfoService.updateAdminAdditionalInfo(USER_ID, new AdminAdditionalInfoRequest(AdminRole.MASTER, "김선생", false));

        assertThat(user.getAdminRole()).isEqualTo(AdminRole.MASTER);
    }

    @Test
    void 연결된_계정이_이미_VOID면_같은_역할을_다시_보내도_통과한다() {
        UserEntity user = givenTeacher("teacher@gsm.hs.kr", AdminRole.VOID, true);

        userService.updateCurrentUser(caller(user), new UpdateCurrentUserRequest(null, null, AdminRole.VOID, "1팀", null));
        additionalInfoService.updateAdminAdditionalInfo(USER_ID, new AdminAdditionalInfoRequest(AdminRole.VOID, "김선생", false));

        assertThat(user.getAdminRole()).isEqualTo(AdminRole.VOID);
    }

    @Test
    void 연결된_계정이_역할_없이_팀만_바꾸면_통과한다() {
        UserEntity user = givenTeacher("teacher@gsm.hs.kr", AdminRole.GENERAL_TEACHER, true);

        userService.updateCurrentUser(caller(user), new UpdateCurrentUserRequest(null, null, null, "2팀", null));

        assertThat(user.getAdminRole()).isEqualTo(AdminRole.GENERAL_TEACHER);
        assertThat(user.getAdminTeam()).isEqualTo("2팀");
    }

    @Test
    void 연결되지_않은_DataGSM_선생님은_기존처럼_MASTER를_고를_수_있다() {
        UserEntity user = givenTeacher("teacher@gsm.hs.kr", AdminRole.MAJOR_TEACHER, false);

        userService.updateCurrentUser(caller(user), new UpdateCurrentUserRequest(null, null, AdminRole.MASTER, null, null));

        assertThat(user.getAdminRole()).isEqualTo(AdminRole.MASTER);
    }

    @Test
    void 연결되지_않은_DataGSM_선생님은_추가정보에서도_MASTER를_고를_수_있다() {
        UserEntity user = givenTeacher("teacher@gsm.hs.kr", null, false);

        additionalInfoService.updateAdminAdditionalInfo(USER_ID, new AdminAdditionalInfoRequest(AdminRole.MASTER, "김선생", false));

        assertThat(user.getAdminRole()).isEqualTo(AdminRole.MASTER);
    }

    @Test
    void 연결되지_않은_DataGSM_선생님의_VOID_선택은_기존_selfAssignment_규칙대로_403() {
        UserEntity user = givenTeacher("teacher@gsm.hs.kr", AdminRole.MAJOR_TEACHER, false);

        assertThatThrownBy(() -> userService.updateCurrentUser(caller(user),
                new UpdateCurrentUserRequest(null, null, AdminRole.VOID, null, null)))
                .isInstanceOfSatisfying(ResponseStatusException.class, e -> {
                    assertThat(e).isNotInstanceOf(AuthException.class);
                    assertThat(e.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(e.getReason()).isEqualTo("VOID 권한은 직접 지정할 수 없습니다.");
                });
        assertThat(user.getAdminRole()).isEqualTo(AdminRole.MAJOR_TEACHER);
    }

    @Test
    void 연결되지_않은_VOID는_VOID를_다시_골라도_된다() {
        UserEntity user = givenTeacher("void@gmail.com", AdminRole.VOID, false);

        userService.updateCurrentUser(caller(user), new UpdateCurrentUserRequest(null, null, AdminRole.VOID, null, null));

        assertThat(user.getAdminRole()).isEqualTo(AdminRole.VOID);
    }

    @Test
    void 합성_계정은_추가정보에서_다른_이름을_보내면_403이고_바뀌지_않는다() {
        UserEntity user = givenTeacher(TeacherCodeEmail.of("김선생"), null, true);

        assertNameFixed(() -> additionalInfoService.updateAdminAdditionalInfo(USER_ID,
                new AdminAdditionalInfoRequest(AdminRole.MAJOR_TEACHER, "김철수", false)));
        assertThat(user.getName()).isEqualTo("김선생");
        assertThat(user.getAdminRole()).isNull();
    }

    @Test
    void 합성_계정이_공백만_다른_같은_이름을_보내면_통과한다() {
        UserEntity user = givenTeacher(TeacherCodeEmail.of("김선생"), null, true);

        additionalInfoService.updateAdminAdditionalInfo(USER_ID,
                new AdminAdditionalInfoRequest(AdminRole.MAJOR_TEACHER, " 김선생\u00A0", false));
        userService.updateCurrentUser(caller(user), new UpdateCurrentUserRequest("  김선생 ", null, null, null, null));

        assertThat(user.getName()).isEqualTo("김선생");
        assertThat(user.getAdminRole()).isEqualTo(AdminRole.MAJOR_TEACHER);
    }

    @Test
    void 합성_계정은_내_정보_수정으로_이름을_바꿀_수_없다() {
        UserEntity user = givenTeacher(TeacherCodeEmail.of("김선생"), AdminRole.MAJOR_TEACHER, true);

        assertNameFixed(() -> userService.updateCurrentUser(caller(user),
                new UpdateCurrentUserRequest("김철수", null, null, null, null)));
        assertThat(user.getName()).isEqualTo("김선생");
        verify(userRepository, never()).save(any());
    }

    @Test
    void 합성_계정이_이름을_비워_보내면_기존_이름을_유지한다() {
        UserEntity user = givenTeacher(TeacherCodeEmail.of("김선생"), AdminRole.MAJOR_TEACHER, true);

        userService.updateCurrentUser(caller(user), new UpdateCurrentUserRequest("  ", null, null, "1팀", null));

        assertThat(user.getName()).isEqualTo("김선생");
        assertThat(user.getAdminTeam()).isEqualTo("1팀");
    }

    @Test
    void DataGSM_계정은_이름을_정규화해서_바꾼다() {
        UserEntity user = givenTeacher("teacher@gsm.hs.kr", null, false);

        additionalInfoService.updateAdminAdditionalInfo(USER_ID,
                new AdminAdditionalInfoRequest(AdminRole.MAJOR_TEACHER, "김  철수 ", false));
        assertThat(user.getName()).isEqualTo("김 철수");

        userService.updateCurrentUser(caller(user), new UpdateCurrentUserRequest("\u00A0박 선생\u00A0", null, null, null, null));
        assertThat(user.getName()).isEqualTo("박 선생");
    }

    @Test
    void 추가정보_이름이_공백뿐이면_400() {
        givenTeacher("teacher@gsm.hs.kr", null, false);

        assertThatThrownBy(() -> additionalInfoService.updateAdminAdditionalInfo(USER_ID,
                new AdminAdditionalInfoRequest(AdminRole.MAJOR_TEACHER, "\u3000", false)))
                .isInstanceOfSatisfying(AuthException.class, e -> {
                    assertThat(e.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(e.getErrorCode()).isEqualTo(AuthErrorCode.TEACHER_NAME_INVALID);
                });
    }

    @Test
    void 추가정보와_내_정보_수정은_사용자_행을_잠금_조회로_읽는다() {
        UserEntity user = givenTeacher("teacher@gsm.hs.kr", AdminRole.MAJOR_TEACHER, false);

        additionalInfoService.updateAdminAdditionalInfo(USER_ID, new AdminAdditionalInfoRequest(AdminRole.MAJOR_TEACHER, "김선생", false));
        userService.updateCurrentUser(caller(user), new UpdateCurrentUserRequest(null, null, null, "1팀", null));

        verify(userRepository, times(2)).findByIdForUpdate(USER_ID);
        verify(userRepository, never()).findById(any());
    }

    @Test
    void 사용자가_없으면_둘_다_401() {
        when(userRepository.findByIdForUpdate(USER_ID)).thenReturn(Optional.empty());
        AuthenticatedUser caller = new AuthenticatedUser(USER_ID, "t@gsm.hs.kr", "김선생", null, Role.ADMIN,
                null, null, false, null);

        assertThatThrownBy(() -> additionalInfoService.updateAdminAdditionalInfo(USER_ID,
                new AdminAdditionalInfoRequest(AdminRole.MAJOR_TEACHER, "김선생", false)))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED));
        assertThatThrownBy(() -> userService.updateCurrentUser(caller,
                new UpdateCurrentUserRequest("김선생", null, null, null, null)))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED));
    }

    private static void assertNameFixed(org.assertj.core.api.ThrowableAssert.ThrowingCallable call) {
        assertThatThrownBy(call).isInstanceOfSatisfying(AuthException.class, e -> {
            assertThat(e.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
            assertThat(e.getErrorCode()).isEqualTo(AuthErrorCode.TEACHER_CODE_NAME_FIXED);
            assertThat(e.getCode()).isEqualTo("TEACHER_CODE_NAME_FIXED");
        });
    }

    @Test
    void isRestrictedForTeacherCode_판정표() {
        assertThat(AdminRole.isRestrictedForTeacherCode(AdminRole.MASTER, AdminRole.MAJOR_TEACHER, true)).isTrue();
        assertThat(AdminRole.isRestrictedForTeacherCode(AdminRole.VOID, null, true)).isTrue();
        assertThat(AdminRole.isRestrictedForTeacherCode(AdminRole.MASTER, AdminRole.MASTER, true)).isFalse();
        assertThat(AdminRole.isRestrictedForTeacherCode(AdminRole.MAJOR_TEACHER, AdminRole.MASTER, true)).isFalse();
        assertThat(AdminRole.isRestrictedForTeacherCode(AdminRole.GENERAL_TEACHER, null, true)).isFalse();
        assertThat(AdminRole.isRestrictedForTeacherCode(null, null, true)).isFalse();
        assertThat(AdminRole.isRestrictedForTeacherCode(AdminRole.MASTER, AdminRole.MAJOR_TEACHER, false)).isFalse();
        assertThat(AdminRole.isRestrictedForTeacherCode(AdminRole.VOID, null, false)).isFalse();
    }

    private UserEntity givenTeacher(String email, AdminRole adminRole, boolean teacherCodeLinked) {
        UserEntity user = new UserEntity(email, "김선생", null, Role.ADMIN);
        if (adminRole != null) {
            user.updateAdminAdditionalInfo(adminRole, "김선생", null, false);
        }
        if (teacherCodeLinked) {
            user.markTeacherCodeLinked();
        }
        ReflectionTestUtils.setField(user, "id", USER_ID);
        when(userRepository.findByIdForUpdate(USER_ID)).thenReturn(Optional.of(user));
        return user;
    }

    private static AuthenticatedUser caller(UserEntity user) {
        return new AuthenticatedUser(USER_ID, user.getEmail(), user.getName(), null, Role.ADMIN,
                user.getAdminRole(), null, false, null);
    }

    private static void assertTeacherCodeRoleForbidden(org.assertj.core.api.ThrowableAssert.ThrowingCallable call) {
        assertThatThrownBy(call).isInstanceOfSatisfying(AuthException.class, e -> {
            assertThat(e.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
            assertThat(e.getErrorCode()).isEqualTo(AuthErrorCode.TEACHER_CODE_ADMIN_ROLE_NOT_ALLOWED);
            assertThat(e.getCode()).isEqualTo("TEACHER_CODE_ADMIN_ROLE_NOT_ALLOWED");
        });
    }
}
