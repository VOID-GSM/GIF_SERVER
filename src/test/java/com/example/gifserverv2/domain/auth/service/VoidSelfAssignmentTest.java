package com.example.gifserverv2.domain.auth.service;

import com.example.gifserverv2.domain.auth.dto.request.AdminAdditionalInfoRequest;
import com.example.gifserverv2.domain.auth.dto.request.UpdateCurrentUserRequest;
import com.example.gifserverv2.domain.project.repository.ProjectMemberRepository;
import com.example.gifserverv2.domain.user.entity.AdminRole;
import com.example.gifserverv2.domain.user.entity.Role;
import com.example.gifserverv2.domain.user.entity.UserEntity;
import com.example.gifserverv2.domain.user.repository.UserRepository;
import com.example.gifserverv2.domain.user.service.ExternalProfileService;
import com.example.gifserverv2.domain.user.service.UserService;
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
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class VoidSelfAssignmentTest {

    private static final long USER_ID = 1L;

    @Mock UserRepository userRepository;
    @Mock GithubOAuthClient githubOAuthClient;
    @Mock ProjectMemberRepository projectMemberRepository;
    @Mock JwtTokenProvider jwtTokenProvider;
    @Mock ExternalProfileService externalProfileService;

    private AdditionalInfoService additionalInfoService;
    private UserService userService;

    @BeforeEach
    void setUp() {
        additionalInfoService = new AdditionalInfoService(userRepository);
        userService = new UserService(userRepository, githubOAuthClient, projectMemberRepository, jwtTokenProvider,
                externalProfileService);
        when(jwtTokenProvider.createToken(org.mockito.ArgumentMatchers.any())).thenReturn("jwt");
    }

    @Test
    void 선생님이_추가_정보에서_VOID를_고르면_403이고_바뀌지_않는다() {
        UserEntity teacher = givenTeacher(null);

        assertForbidden(() -> additionalInfoService.updateAdminAdditionalInfo(USER_ID,
                new AdminAdditionalInfoRequest(AdminRole.VOID, "김선생", false)));

        assertThat(teacher.getAdminRole()).isNull();
    }

    @Test
    void 선생님이_내_정보_수정에서_VOID로_바꾸면_403이고_바뀌지_않는다() {
        UserEntity teacher = givenTeacher(AdminRole.MAJOR_TEACHER);

        assertForbidden(() -> userService.updateCurrentUser(caller(AdminRole.MAJOR_TEACHER),
                new UpdateCurrentUserRequest(null, null, AdminRole.VOID, null, null)));

        assertThat(teacher.getAdminRole()).isEqualTo(AdminRole.MAJOR_TEACHER);
    }

    @Test
    void 이미_VOID인_사용자는_VOID를_다시_골라도_된다() {
        UserEntity voidUser = givenTeacher(AdminRole.VOID);

        additionalInfoService.updateAdminAdditionalInfo(USER_ID, new AdminAdditionalInfoRequest(AdminRole.VOID, "보이드", false));
        userService.updateCurrentUser(caller(AdminRole.VOID), new UpdateCurrentUserRequest(null, null, null, "1팀", null));

        assertThat(voidUser.getAdminRole()).isEqualTo(AdminRole.VOID);
        assertThat(voidUser.getAdminTeam()).isEqualTo("1팀");
    }

    @Test
    void MASTER_자기_지정은_지금처럼_허용한다() {
        UserEntity teacher = givenTeacher(null);

        additionalInfoService.updateAdminAdditionalInfo(USER_ID, new AdminAdditionalInfoRequest(AdminRole.MASTER, "김선생", false));

        assertThat(teacher.getAdminRole()).isEqualTo(AdminRole.MASTER);
    }

    private UserEntity givenTeacher(AdminRole adminRole) {
        UserEntity user = new UserEntity("teacher@gsm.hs.kr", "김선생", null, Role.ADMIN);
        if (adminRole != null) {
            user.updateAdminAdditionalInfo(adminRole, "김선생", null, false);
        }
        when(userRepository.findByIdForUpdate(USER_ID)).thenReturn(Optional.of(user));
        return user;
    }

    private static AuthenticatedUser caller(AdminRole adminRole) {
        return new AuthenticatedUser(USER_ID, "teacher@gsm.hs.kr", "김선생", null, Role.ADMIN, adminRole, null, false, null);
    }

    private static void assertForbidden(Runnable action) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(ResponseStatusException.class,
                e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN));
    }
}
