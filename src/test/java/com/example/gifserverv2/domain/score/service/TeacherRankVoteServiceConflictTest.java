package com.example.gifserverv2.domain.score.service;

import com.example.gifserverv2.domain.project.entity.Project;
import com.example.gifserverv2.domain.project.repository.ProjectRepository;
import com.example.gifserverv2.domain.score.dto.request.CreateTeacherRankVoteRequest;
import com.example.gifserverv2.domain.score.entity.TeacherRankVoteJpaEntity;
import com.example.gifserverv2.domain.score.repository.TeacherRankVoteJpaRepository;
import com.example.gifserverv2.domain.user.entity.AdminRole;
import com.example.gifserverv2.domain.user.entity.Role;
import com.example.gifserverv2.global.security.AuthenticatedUser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;

/**
 * 같은 선생님이 같은 학년 투표를 동시에 저장해서 유니크 제약이나 잠금에서 막히는 경우를 재현한다.
 */
@ExtendWith(MockitoExtension.class)
class TeacherRankVoteServiceConflictTest {

    @Mock TeacherRankVoteJpaRepository voteRepository;
    @Mock ProjectRepository projectRepository;
    @Mock EvaluationPeriodService periodService;
    @Mock ScoreSupport support;
    @InjectMocks TeacherRankVoteService service;

    private final AuthenticatedUser teacher =
            new AuthenticatedUser(1L, "teacher@gsm.hs.kr", "선생님", null, Role.ADMIN, AdminRole.MAJOR_TEACHER, null, false, null);

    @BeforeEach
    void setUp() {
        List<Project> projects = List.of(project(10L), project(11L));
        given(projectRepository.findAllById(anyCollection())).willReturn(projects);
        given(projectRepository.findByGrade(1)).willReturn(projects);
    }

    @Test
    void 저장_중_유니크_제약에_걸리면_409() {
        given(voteRepository.save(any(TeacherRankVoteJpaEntity.class)))
                .willThrow(new DataIntegrityViolationException("uk_teacher_rank_vote_evaluator_grade_rank"));

        assertConflict();
    }

    @Test
    void 삭제_중_잠금을_얻지_못하면_409() {
        willThrow(new CannotAcquireLockException("deadlock")).given(voteRepository).deleteByEvaluatorIdAndGrade(1L, 1);

        assertConflict();
    }

    private void assertConflict() {
        assertThatThrownBy(() -> service.saveMyVote(teacher, new CreateTeacherRankVoteRequest(1, 10L, 11L, null)))
                .isInstanceOfSatisfying(ResponseStatusException.class, e -> {
                    assertThat(e.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(e.getReason()).isEqualTo("동시에 투표 저장 요청이 들어왔습니다. 다시 시도해 주세요.");
                });
    }

    private static Project project(Long id) {
        return Project.builder().id(id).name("P" + id).teamName("T" + id).build();
    }
}
