package com.example.gifserverv2.domain.user.service;

import com.example.gifserverv2.domain.auth.dto.request.UpdateCurrentUserRequest;
import com.example.gifserverv2.domain.auth.exception.AuthErrorCode;
import com.example.gifserverv2.domain.auth.exception.AuthException;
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
class TeacherCodeAccountNameTest {

    private static final long USER_ID = 1L;

    @Mock UserRepository userRepository;
    @Mock GithubOAuthClient githubOAuthClient;
    @Mock ProjectMemberRepository projectMemberRepository;
    @Mock JwtTokenProvider jwtTokenProvider;
    @Mock ExternalProfileService externalProfileService;

    private UserService userService;

    @BeforeEach
    void setUp() {
        userService = new UserService(userRepository, githubOAuthClient, projectMemberRepository, jwtTokenProvider,
                externalProfileService);
        when(jwtTokenProvider.createToken(any())).thenReturn("jwt");
    }

    @Test
    void 연결된_계정이_역할_없이_팀만_바꾸면_통과한다() {
        UserEntity user = givenTeacher("teacher@gsm.hs.kr", AdminRole.GENERAL_TEACHER, true);

        userService.updateCurrentUser(caller(user), new UpdateCurrentUserRequest(null, null, "2팀"));

        assertThat(user.getAdminRole()).isEqualTo(AdminRole.GENERAL_TEACHER);
        assertThat(user.getAdminTeam()).isEqualTo("2팀");
    }

    @Test
    void 합성_계정이_공백만_다른_같은_이름을_보내면_통과한다() {
        UserEntity user = givenTeacher(TeacherCodeEmail.of("김선생"), AdminRole.MAJOR_TEACHER, true);

        userService.updateCurrentUser(caller(user), new UpdateCurrentUserRequest("  김선생 ", null, null));

        assertThat(user.getName()).isEqualTo("김선생");
        assertThat(user.getAdminRole()).isEqualTo(AdminRole.MAJOR_TEACHER);
    }

    @Test
    void 합성_계정은_내_정보_수정으로_이름을_바꿀_수_없다() {
        UserEntity user = givenTeacher(TeacherCodeEmail.of("김선생"), AdminRole.MAJOR_TEACHER, true);

        assertNameFixed(() -> userService.updateCurrentUser(caller(user),
                new UpdateCurrentUserRequest("김철수", null, null)));
        assertThat(user.getName()).isEqualTo("김선생");
        verify(userRepository, never()).save(any());
    }

    @Test
    void 합성_계정이_이름을_비워_보내면_기존_이름을_유지한다() {
        UserEntity user = givenTeacher(TeacherCodeEmail.of("김선생"), AdminRole.MAJOR_TEACHER, true);

        userService.updateCurrentUser(caller(user), new UpdateCurrentUserRequest("  ", null, "1팀"));

        assertThat(user.getName()).isEqualTo("김선생");
        assertThat(user.getAdminTeam()).isEqualTo("1팀");
    }

    @Test
    void DataGSM_계정은_이름을_정규화해서_바꾼다() {
        UserEntity user = givenTeacher("teacher@gsm.hs.kr", AdminRole.MAJOR_TEACHER, false);

        userService.updateCurrentUser(caller(user), new UpdateCurrentUserRequest("\u00A0박 선생\u00A0", null, null));
        assertThat(user.getName()).isEqualTo("박 선생");
    }

    @Test
    void 내_정보_수정은_사용자_행을_잠금_조회로_읽는다() {
        UserEntity user = givenTeacher("teacher@gsm.hs.kr", AdminRole.MAJOR_TEACHER, false);

        userService.updateCurrentUser(caller(user), new UpdateCurrentUserRequest(null, null, "1팀"));

        verify(userRepository, times(1)).findByIdForUpdate(USER_ID);
        verify(userRepository, never()).findById(any());
    }

    @Test
    void 사용자가_없으면_401() {
        when(userRepository.findByIdForUpdate(USER_ID)).thenReturn(Optional.empty());
        AuthenticatedUser caller = new AuthenticatedUser(USER_ID, "t@gsm.hs.kr", "김선생", null, Role.ADMIN,
                null, null, false, null);

        assertThatThrownBy(() -> userService.updateCurrentUser(caller,
                new UpdateCurrentUserRequest("김선생", null, null)))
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
}
