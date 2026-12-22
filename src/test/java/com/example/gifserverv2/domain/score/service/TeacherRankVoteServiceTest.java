package com.example.gifserverv2.domain.score.service;

import com.example.gifserverv2.domain.project.entity.Project;
import com.example.gifserverv2.domain.project.entity.ProjectMember;
import com.example.gifserverv2.domain.project.repository.ProjectMemberRepository;
import com.example.gifserverv2.domain.project.repository.ProjectRepository;
import com.example.gifserverv2.domain.score.dto.request.CreateTeacherRankVoteRequest;
import com.example.gifserverv2.domain.score.dto.response.GetTeacherRankVoteResponse;
import com.example.gifserverv2.domain.score.dto.response.GetVoteResultResponse;
import com.example.gifserverv2.domain.score.entity.EvaluationPeriod;
import com.example.gifserverv2.domain.score.entity.ScoreCategory;
import com.example.gifserverv2.domain.score.entity.TeacherRankVoteJpaEntity;
import com.example.gifserverv2.domain.score.repository.EvaluationPeriodRepository;
import com.example.gifserverv2.domain.score.repository.TeacherRankVoteJpaRepository;
import com.example.gifserverv2.domain.user.entity.AdminRole;
import com.example.gifserverv2.domain.user.entity.ClientRole;
import com.example.gifserverv2.domain.user.entity.Role;
import com.example.gifserverv2.domain.user.entity.UserEntity;
import com.example.gifserverv2.domain.user.repository.UserRepository;
import com.example.gifserverv2.global.security.AuthenticatedUser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

/**
 * 테스트 트랜잭션을 끄고 실제로 커밋한다. 서비스의 @Transactional 누락과, 삭제 후 같은 키로 다시 넣을 때의
 * 유니크 제약 충돌을 잡기 위해서다.
 */
@DataJpaTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect"
})
@Import({TeacherRankVoteService.class, EvaluationPeriodService.class, ScoreSupport.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class TeacherRankVoteServiceTest {

    @Autowired TeacherRankVoteService service;
    @Autowired TeacherRankVoteJpaRepository voteRepository;
    @Autowired EvaluationPeriodRepository periodRepository;
    @Autowired ProjectRepository projectRepository;
    @Autowired ProjectMemberRepository memberRepository;
    @Autowired UserRepository userRepository;

    private final AuthenticatedUser majorTeacher = teacher(101L, AdminRole.MAJOR_TEACHER);
    private final AuthenticatedUser generalTeacher = teacher(102L, AdminRole.GENERAL_TEACHER);
    private final AuthenticatedUser master = teacher(103L, AdminRole.MASTER);

    private final AtomicInteger studentSeq = new AtomicInteger();

    private Long a1;
    private Long b1;
    private Long c1;
    private Long d1;
    private Long a2;

    @BeforeEach
    void setUp() {
        a1 = saveProjectWithMember("A팀", 1);
        b1 = saveProjectWithMember("B팀", 1);
        c1 = saveProjectWithMember("C팀", 1);
        d1 = saveProjectWithMember("D팀", 1);
        a2 = saveProjectWithMember("2학년팀", 2);
        openVotePeriod();
    }

    @AfterEach
    void tearDown() {
        voteRepository.deleteAll();
        periodRepository.deleteAll();
        memberRepository.deleteAll();
        projectRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    void 저장한_투표를_조회하면_칸별_프로젝트가_나온다() {
        GetTeacherRankVoteResponse saved = service.saveMyVote(majorTeacher, vote(1, a1, b1, c1));

        assertThat(saved).isEqualTo(new GetTeacherRankVoteResponse(1, a1, b1, c1));
        assertThat(service.getMyVote(majorTeacher, 1)).isEqualTo(new GetTeacherRankVoteResponse(1, a1, b1, c1));
        assertThat(voteRepository.count()).isEqualTo(3);
    }

    @Test
    void 투표하지_않았으면_세_칸_모두_null이다() {
        assertThat(service.getMyVote(majorTeacher, 1)).isEqualTo(new GetTeacherRankVoteResponse(1, null, null, null));
    }

    @Test
    void 다시_저장하면_통째로_바뀌고_일등과_이등을_맞바꿔도_유니크_제약에_걸리지_않는다() {
        service.saveMyVote(majorTeacher, vote(1, a1, b1, c1));

        service.saveMyVote(majorTeacher, vote(1, b1, a1, d1));

        assertThat(service.getMyVote(majorTeacher, 1)).isEqualTo(new GetTeacherRankVoteResponse(1, b1, a1, d1));
        assertThat(voteRepository.count()).isEqualTo(3);
    }

    @Test
    void 같은_본문을_다시_보내도_결과가_같다() {
        service.saveMyVote(majorTeacher, vote(1, a1, b1, c1));
        service.saveMyVote(majorTeacher, vote(1, a1, b1, c1));

        assertThat(service.getMyVote(majorTeacher, 1)).isEqualTo(new GetTeacherRankVoteResponse(1, a1, b1, c1));
        assertThat(voteRepository.count()).isEqualTo(3);
    }

    @Test
    void null인_칸은_저장하지_않는다() {
        service.saveMyVote(majorTeacher, vote(1, a1, b1, c1));

        GetTeacherRankVoteResponse saved = service.saveMyVote(majorTeacher, vote(1, c1, null, a1));

        assertThat(saved).isEqualTo(new GetTeacherRankVoteResponse(1, c1, null, a1));
        assertThat(service.getMyVote(majorTeacher, 1)).isEqualTo(new GetTeacherRankVoteResponse(1, c1, null, a1));
        assertThat(voteRepository.findAll()).extracting(TeacherRankVoteJpaEntity::getVoteRank).containsExactlyInAnyOrder(1, 3);
    }

    @Test
    void 세_칸_모두_null이면_그_학년_투표를_모두_지운다() {
        service.saveMyVote(majorTeacher, vote(1, a1, b1, c1));
        service.saveMyVote(majorTeacher, vote(2, a2, null, null));

        GetTeacherRankVoteResponse saved = service.saveMyVote(majorTeacher, vote(1, null, null, null));

        assertThat(saved).isEqualTo(new GetTeacherRankVoteResponse(1, null, null, null));
        assertThat(service.getMyVote(majorTeacher, 1)).isEqualTo(new GetTeacherRankVoteResponse(1, null, null, null));
        assertThat(service.getMyVote(majorTeacher, 2)).isEqualTo(new GetTeacherRankVoteResponse(2, a2, null, null));
    }

    @Test
    void 다른_학년과_다른_선생님의_투표는_건드리지_않는다() {
        service.saveMyVote(majorTeacher, vote(2, a2, null, null));
        service.saveMyVote(generalTeacher, vote(1, c1, b1, a1));

        service.saveMyVote(majorTeacher, vote(1, a1, b1, c1));

        assertThat(service.getMyVote(majorTeacher, 2)).isEqualTo(new GetTeacherRankVoteResponse(2, a2, null, null));
        assertThat(service.getMyVote(generalTeacher, 1)).isEqualTo(new GetTeacherRankVoteResponse(1, c1, b1, a1));
    }

    @Test
    void 같은_팀을_두_칸에_고르면_400이고_기존_투표는_그대로다() {
        service.saveMyVote(majorTeacher, vote(1, a1, b1, c1));

        assertStatus(HttpStatus.BAD_REQUEST, "1·2·3등에 같은 팀을 중복해서 고를 수 없습니다.",
                () -> service.saveMyVote(majorTeacher, vote(1, d1, d1, null)));
        assertStatus(HttpStatus.BAD_REQUEST, "1·2·3등에 같은 팀을 중복해서 고를 수 없습니다.",
                () -> service.saveMyVote(majorTeacher, vote(1, a1, null, a1)));

        assertThat(service.getMyVote(majorTeacher, 1)).isEqualTo(new GetTeacherRankVoteResponse(1, a1, b1, c1));
    }

    @Test
    void 다른_학년_프로젝트는_400이고_없는_프로젝트는_404다() {
        assertStatus(HttpStatus.BAD_REQUEST, "해당 학년의 프로젝트가 아닙니다.",
                () -> service.saveMyVote(majorTeacher, vote(1, a1, a2, null)));
        assertStatus(HttpStatus.BAD_REQUEST, "해당 학년의 프로젝트가 아닙니다.",
                () -> service.saveMyVote(majorTeacher, vote(2, a1, null, null)));
        assertStatus(HttpStatus.NOT_FOUND, "프로젝트를 찾을 수 없습니다.",
                () -> service.saveMyVote(majorTeacher, vote(1, a1, 99999L, null)));

        assertThat(voteRepository.count()).isZero();
    }

    @Test
    void 팀원이_없는_프로젝트는_어느_학년에도_속하지_않는다() {
        Long empty = projectRepository.save(Project.builder().name("빈팀").teamName("빈팀").build()).getId();

        assertStatus(HttpStatus.BAD_REQUEST, "해당 학년의 프로젝트가 아닙니다.",
                () -> service.saveMyVote(majorTeacher, vote(1, empty, null, null)));
    }

    @Test
    void 학년이_1_2가_아니면_400이다() {
        assertStatus(HttpStatus.BAD_REQUEST, "학년은 1 또는 2여야 합니다.", () -> service.getMyVote(majorTeacher, 3));
        assertStatus(HttpStatus.BAD_REQUEST, "학년은 1 또는 2여야 합니다.", () -> service.getResult(master, 0));
        assertStatus(HttpStatus.BAD_REQUEST, "학년은 1 또는 2여야 합니다.",
                () -> service.saveMyVote(majorTeacher, vote(3, a1, null, null)));
    }

    @Test
    void 투표_기간_밖이면_400이다() {
        LocalDateTime now = LocalDateTime.now();
        periodRepository.save(new EvaluationPeriod(ScoreCategory.VOTE, now.minusDays(3), now.minusDays(1)));

        assertStatus(HttpStatus.BAD_REQUEST, "순위 투표 기간이 아닙니다.",
                () -> service.saveMyVote(majorTeacher, vote(1, a1, b1, c1)));
        assertThat(voteRepository.count()).isZero();
        assertThat(service.getMyVote(majorTeacher, 1)).isEqualTo(new GetTeacherRankVoteResponse(1, null, null, null));
    }

    @Test
    void VOID와_adminRole이_없는_계정은_투표할_수_없다() {
        AuthenticatedUser voidUser = teacher(201L, AdminRole.VOID);
        AuthenticatedUser noRole = teacher(202L, null);

        assertStatus(HttpStatus.FORBIDDEN, "VOID 권한은 점수를 부여할 권한이 없습니다.",
                () -> service.saveMyVote(voidUser, vote(1, a1, b1, c1)));
        assertStatus(HttpStatus.FORBIDDEN, "VOID 권한은 점수를 부여할 권한이 없습니다.", () -> service.getMyVote(voidUser, 1));
        assertStatus(HttpStatus.FORBIDDEN, "순위 투표 권한이 없습니다.",
                () -> service.saveMyVote(noRole, vote(1, a1, b1, c1)));
        assertStatus(HttpStatus.FORBIDDEN, "순위 투표 권한이 없습니다.", () -> service.getMyVote(noRole, 1));
        assertThat(voteRepository.count()).isZero();
    }

    @Test
    void 권한을_기간보다_먼저_확인한다() {
        LocalDateTime now = LocalDateTime.now();
        periodRepository.save(new EvaluationPeriod(ScoreCategory.VOTE, now.minusDays(3), now.minusDays(1)));

        assertStatus(HttpStatus.FORBIDDEN, "VOID 권한은 점수를 부여할 권한이 없습니다.",
                () -> service.saveMyVote(teacher(201L, AdminRole.VOID), vote(1, a1, b1, c1)));
    }

    @Test
    void 결과는_득표_총점과_동점_규칙으로_정렬하고_표가_없는_팀도_포함한다() {
        service.saveMyVote(majorTeacher, vote(1, a1, b1, c1));
        service.saveMyVote(generalTeacher, vote(1, b1, c1, d1));
        service.saveMyVote(master, vote(1, a1, b1, c1));

        List<GetVoteResultResponse> result = service.getResult(master, 1);

        // A: 1등 2표 = 10, B: 1등 1표 + 2등 2표 = 11, C: 2등 1표 + 3등 2표 = 5, D: 3등 1표 = 1
        assertThat(result).extracting(GetVoteResultResponse::projectId, GetVoteResultResponse::rank,
                        GetVoteResultResponse::totalScore, GetVoteResultResponse::firstCount,
                        GetVoteResultResponse::secondCount, GetVoteResultResponse::thirdCount,
                        GetVoteResultResponse::isTied)
                .containsExactly(
                        tuple(b1, 1, 11, 1, 2, 0, false),
                        tuple(a1, 2, 10, 2, 0, 0, false),
                        tuple(c1, 3, 5, 0, 1, 2, false),
                        tuple(d1, 4, 1, 0, 0, 1, false));
        assertThat(result.get(0).teamName()).isEqualTo("B팀");
    }

    @Test
    void 결과에서_총점과_일등_이등_표가_같으면_공동_순위이고_표_없는_팀들은_공동_꼴찌다() {
        service.saveMyVote(majorTeacher, vote(1, a1, b1, null));
        service.saveMyVote(generalTeacher, vote(1, b1, a1, null));

        List<GetVoteResultResponse> result = service.getResult(majorTeacher, 1);

        assertThat(result).extracting(GetVoteResultResponse::projectId, GetVoteResultResponse::rank,
                        GetVoteResultResponse::totalScore, GetVoteResultResponse::isTied)
                .containsExactly(
                        tuple(a1, 1, 8, true),
                        tuple(b1, 1, 8, true),
                        tuple(c1, 3, 0, true),
                        tuple(d1, 3, 0, true));
    }

    @Test
    void 학년에서_빠진_팀에_들어간_표는_결과에서_무시된다() {
        service.saveMyVote(majorTeacher, vote(1, a1, b1, c1));
        memberRepository.deleteAll(memberRepository.findAll().stream()
                .filter(m -> m.getProject().getId().equals(a1))
                .toList());

        List<GetVoteResultResponse> result = service.getResult(majorTeacher, 1);

        assertThat(result).extracting(GetVoteResultResponse::projectId).containsExactly(b1, c1, d1);
        assertThat(service.getMyVote(majorTeacher, 1)).isEqualTo(new GetTeacherRankVoteResponse(1, a1, b1, c1));
    }

    @Test
    void 결과는_VOID도_볼_수_있고_역할이_없는_관리자는_볼_수_없다() {
        assertStatus(HttpStatus.FORBIDDEN, "투표 결과를 조회할 권한이 없습니다.",
                () -> service.getResult(teacher(202L, null), 1));
        assertThat(service.getResult(teacher(201L, AdminRole.VOID), 2)).extracting(GetVoteResultResponse::projectId).containsExactly(a2);
    }

    @Test
    void 학년을_지정하지_않은_집계는_모든_학년의_표를_합친다() {
        service.saveMyVote(majorTeacher, vote(1, a1, null, null));
        service.saveMyVote(majorTeacher, vote(2, a2, null, null));

        assertThat(service.tallyByProject(null))
                .containsEntry(a1, VoteTally.ofCounts(1, 0, 0))
                .containsEntry(a2, VoteTally.ofCounts(1, 0, 0))
                .hasSize(2);
        assertThat(service.tallyByProject(2)).containsOnlyKeys(a2);
    }

    private Long saveProjectWithMember(String teamName, int grade) {
        Project project = projectRepository.save(Project.builder().name(teamName).teamName(teamName).build());
        int seq = studentSeq.incrementAndGet();
        String studentNumber = grade + String.format("%03d", seq);
        Long userId = userRepository.save(new UserEntity("s" + studentNumber + "@gsm.hs.kr", "학생" + seq, studentNumber, Role.USER)).getId();
        memberRepository.save(ProjectMember.builder().project(project).userId(userId).role(ClientRole.LEADER).part("백엔드").build());
        return project.getId();
    }

    private void openVotePeriod() {
        LocalDateTime now = LocalDateTime.now();
        periodRepository.save(new EvaluationPeriod(ScoreCategory.VOTE, now.minusDays(1), now.plusDays(1)));
    }

    private static CreateTeacherRankVoteRequest vote(Integer grade, Long first, Long second, Long third) {
        return new CreateTeacherRankVoteRequest(grade, first, second, third);
    }

    private void assertStatus(HttpStatus status, String reason, Runnable action) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(ResponseStatusException.class, e -> {
                    assertThat(e.getStatusCode()).isEqualTo(status);
                    assertThat(e.getReason()).isEqualTo(reason);
                });
    }

    private static AuthenticatedUser teacher(Long userId, AdminRole adminRole) {
        return new AuthenticatedUser(userId, "teacher" + userId + "@gsm.hs.kr", "선생님", null, Role.ADMIN, adminRole, null, false, null);
    }
}
