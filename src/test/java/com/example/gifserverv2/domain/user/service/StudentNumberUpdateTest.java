package com.example.gifserverv2.domain.user.service;

import com.example.gifserverv2.domain.auth.dto.request.UpdateCurrentUserRequest;
import com.example.gifserverv2.domain.auth.service.GithubOAuthClient;
import com.example.gifserverv2.domain.project.repository.ProjectMemberRepository;
import com.example.gifserverv2.domain.user.entity.ClientRole;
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
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class StudentNumberUpdateTest {

    private static final long USER_ID = 1L;

    @Mock UserRepository userRepository;
    @Mock GithubOAuthClient githubOAuthClient;
    @Mock ProjectMemberRepository projectMemberRepository;
    @Mock JwtTokenProvider jwtTokenProvider;
    @Mock ExternalProfileService externalProfileService;

    private UserService userService;
    private UserEntity student;

    @BeforeEach
    void setUp() {
        userService = new UserService(userRepository, githubOAuthClient, projectMemberRepository, jwtTokenProvider,
                externalProfileService);
        student = new UserEntity("s2101@gsm.hs.kr", "김학생", "2101", Role.USER, "2");
        when(userRepository.findByIdForUpdate(USER_ID)).thenReturn(Optional.of(student));
        when(jwtTokenProvider.createToken(any())).thenReturn("jwt");
    }

    @Test
    void 학생이_다른_학번으로_바꾸면_403이고_바뀌지_않는다() {
        assertThatThrownBy(() -> userService.updateCurrentUser(caller(),
                new UpdateCurrentUserRequest(null, "2199", null, null, null)))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN));

        assertThat(student.getStudentNumber()).isEqualTo("2101");
    }

    @Test
    void 지금과_같은_학번을_보내거나_생략하면_이름만_바뀐다() {
        userService.updateCurrentUser(caller(), new UpdateCurrentUserRequest("새이름", "2101", null, null, null));
        userService.updateCurrentUser(caller(), new UpdateCurrentUserRequest("또바뀐이름", null, null, null, null));

        assertThat(student.getName()).isEqualTo("또바뀐이름");
        assertThat(student.getStudentNumber()).isEqualTo("2101");
    }

    private static AuthenticatedUser caller() {
        return new AuthenticatedUser(USER_ID, "s2101@gsm.hs.kr", "김학생", "2101", Role.USER, null, null, false,
                ClientRole.MEMBER);
    }
}
