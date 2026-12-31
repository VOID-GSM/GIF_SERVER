package com.example.gifserverv2.domain.score.service;

import com.example.gifserverv2.global.config.ClockConfig;
import com.example.gifserverv2.domain.award.service.AwardResultService;
import com.example.gifserverv2.domain.award.service.AwardSettingService;
import com.example.gifserverv2.domain.award.service.AwardTieDecisionService;
import com.example.gifserverv2.domain.project.entity.Project;
import com.example.gifserverv2.domain.project.entity.ProjectMember;
import com.example.gifserverv2.domain.project.repository.ProjectMemberRepository;
import com.example.gifserverv2.domain.project.repository.ProjectRepository;
import com.example.gifserverv2.domain.push.event.ScorePublishedEvent;
import com.example.gifserverv2.domain.score.dto.response.GetScoreNoticeResponse;
import com.example.gifserverv2.domain.score.dto.response.GetScoreRankResponse;
import com.example.gifserverv2.domain.score.dto.response.GetScoreSummaryResponse;
import com.example.gifserverv2.domain.score.entity.ScoreNotice;
import com.example.gifserverv2.domain.score.entity.TeacherRankVoteJpaEntity;
import com.example.gifserverv2.domain.score.repository.ScoreNoticeRepository;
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
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

@DataJpaTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect"
})
@Import({ScoreNoticeService.class, JudgingWinnerService.class, ScoreNoticeSnapshotReader.class,
        TeacherRankVoteService.class, EvaluationPeriodService.class, ScoreSupport.class,
        AwardResultService.class, AwardSettingService.class, AwardTieDecisionService.class, ClockConfig.class,
        JacksonAutoConfiguration.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@RecordApplicationEvents
class ScoreNoticeServiceVoteTest {

    @Autowired ScoreNoticeService service;
    @Autowired TeacherRankVoteJpaRepository voteRepository;
    @Autowired ScoreNoticeRepository noticeRepository;
    @Autowired ProjectRepository projectRepository;
    @Autowired ProjectMemberRepository memberRepository;
    @Autowired UserRepository userRepository;
    @Autowired ApplicationEvents events;

    private final AuthenticatedUser master =
            new AuthenticatedUser(1L, "master@gsm.hs.kr", "선생님", null, Role.ADMIN, AdminRole.MASTER, null, false, null);
    private final AuthenticatedUser student =
            new AuthenticatedUser(2L, "s1001@gsm.hs.kr", "학생", "1001", Role.USER, null, null, false, null);
    private final AtomicInteger studentSeq = new AtomicInteger();

    private Long a1;
    private Long b1;
    private Long c1;
    private Long a2;
    private Long b2;

    @BeforeEach
    void setUp() {
        a1 = saveProjectWithMember("A팀", 1);
        b1 = saveProjectWithMember("B팀", 1);
        c1 = saveProjectWithMember("C팀", 1);
        a2 = saveProjectWithMember("2A팀", 2);
        b2 = saveProjectWithMember("2B팀", 2);

        // 1학년: A 1등 1표 + 2등 1표 = 8, B 2등 1표 + 1등 1표 = 8 (공동), C 3등 2표 = 2
        saveVote(101L, 1, a1, b1, c1);
        saveVote(102L, 1, b1, a1, c1);
        // 2학년: B 1등 = 5, A 2등 = 3
        saveVote(101L, 2, b2, a2, null);
    }

    @AfterEach
    void tearDown() {
        noticeRepository.deleteAll();
        voteRepository.deleteAll();
        memberRepository.deleteAll();
        projectRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    void 성적_공지_알림은_재학생과_선생님에게만_간다() {
        Long teacherId = userRepository.save(new UserEntity("t@gsm.hs.kr", "선생님", null, Role.ADMIN, null)).getId();
        Long externalId = userRepository.save(new UserEntity("visitor@gmail.com", "방문객", null, Role.EXTERNAL)).getId();
        List<Long> studentIds = memberRepository.findAll().stream().map(ProjectMember::getUserId).toList();

        service.publish(master);

        ScorePublishedEvent event = events.stream(ScorePublishedEvent.class).findFirst().orElseThrow();
        assertThat(event.userIds()).contains(teacherId).containsAll(studentIds).doesNotContain(externalId);
    }

    @Test
    void 관리자가_아니면_공지_전에는_순위를_볼_수_없다() {
        assertThatThrownBy(() -> service.getRankByGradeAndRank(student, 1, null))
                .isInstanceOfSatisfying(ResponseStatusException.class, e -> {
                    assertThat(e.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(e.getReason()).isEqualTo("순위가 아직 공개되지 않았습니다.");
                });
    }

    @Test
    void 관리자가_아니면_공지_시점의_순위를_보고_공지_후_표가_바뀌어도_그대로다() {
        service.publish(master);
        saveVote(103L, 1, c1, null, null);

        assertThat(service.getRankByGradeAndRank(student, 1, null))
                .extracting(GetScoreRankResponse::rank, GetScoreRankResponse::teamName, GetScoreRankResponse::totalScore)
                .containsExactly(tuple(1, "A팀", 8), tuple(1, "B팀", 8), tuple(3, "C팀", 2));
        assertThat(service.getRankByGradeAndRank(student, null, 1))
                .extracting(GetScoreRankResponse::teamName)
                .containsExactly("A팀", "B팀", "2B팀");
        assertThat(service.getRankByGradeAndRank(master, 1, null))
                .extracting(GetScoreRankResponse::teamName, GetScoreRankResponse::totalScore)
                .containsExactly(tuple("A팀", 8), tuple("B팀", 8), tuple("C팀", 7));
    }

    @Test
    void MASTER가_아닌_관리자는_공지_전에는_순위를_볼_수_없고_공지_후에는_스냅샷을_본다() {
        List<AuthenticatedUser> admins = List.of(admin(11L, AdminRole.MAJOR_TEACHER), admin(12L, AdminRole.GENERAL_TEACHER),
                admin(13L, AdminRole.VOID), admin(14L, null));
        for (AuthenticatedUser admin : admins) {
            assertThatThrownBy(() -> service.getRankByGradeAndRank(admin, 1, null))
                    .isInstanceOfSatisfying(ResponseStatusException.class, e -> {
                        assertThat(e.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
                        assertThat(e.getReason()).isEqualTo("순위가 아직 공개되지 않았습니다.");
                    });
        }

        service.publish(master);
        saveVote(103L, 1, c1, null, null);

        for (AuthenticatedUser admin : admins) {
            assertThat(service.getRankByGradeAndRank(admin, 1, null))
                    .extracting(GetScoreRankResponse::teamName, GetScoreRankResponse::totalScore)
                    .containsExactly(tuple("A팀", 8), tuple("B팀", 8), tuple("C팀", 2));
        }
    }

    @Test
    void 이전_형식의_공지만_있으면_관리자가_아닌_사용자의_순위는_빈_배열이다() {
        noticeRepository.save(new ScoreNotice(true, Instant.now(),
                "[{\"projectId\":1,\"teamName\":\"VOID\",\"averageScore\":234.5,\"scoreCount\":4}]", 1L));

        assertThat(service.getRankByGradeAndRank(student, null, null)).isEmpty();
    }

    @Test
    void rank는_학년의_득표_총점과_동점_규칙으로_순위를_매긴다() {
        List<GetScoreRankResponse> rank = service.getRankByGradeAndRank(master, 1, null);

        assertThat(rank).extracting(GetScoreRankResponse::rank, GetScoreRankResponse::teamName, GetScoreRankResponse::totalScore)
                .containsExactly(tuple(1, "A팀", 8), tuple(1, "B팀", 8), tuple(3, "C팀", 2));
        assertThat(service.getRankByGradeAndRank(master, 1, 3)).extracting(GetScoreRankResponse::teamName).containsExactly("C팀");
        assertThat(service.getRankByGradeAndRank(master, 3, null)).isEmpty();
    }

    @Test
    void 학년_없이_rank를_부르면_모든_학년의_표를_합산한다() {
        projectRepository.save(Project.builder().name("빈팀").teamName("빈팀").build());

        List<GetScoreRankResponse> rank = service.getRankByGradeAndRank(master, null, null);

        assertThat(rank).extracting(GetScoreRankResponse::teamName, GetScoreRankResponse::totalScore)
                .containsExactly(
                        tuple("A팀", 8), tuple("B팀", 8), tuple("2B팀", 5), tuple("2A팀", 3), tuple("C팀", 2), tuple("빈팀", 0));
    }

    @Test
    void 공지는_학년별_순위_스냅샷을_저장하고_조회하면_그대로_나온다() {
        service.publish(master);

        GetScoreNoticeResponse notice = service.getCurrentNotice();

        assertThat(notice.isPublished()).isTrue();
        assertThat(notice.scores())
                .extracting(GetScoreSummaryResponse::projectId, GetScoreSummaryResponse::grade, GetScoreSummaryResponse::rank,
                        GetScoreSummaryResponse::totalScore, GetScoreSummaryResponse::firstCount,
                        GetScoreSummaryResponse::secondCount, GetScoreSummaryResponse::thirdCount,
                        GetScoreSummaryResponse::isTied, GetScoreSummaryResponse::averageScore,
                        GetScoreSummaryResponse::scoreCount)
                .containsExactly(
                        tuple(a1, 1, 1, 8, 1, 1, 0, true, 8.0, 2),
                        tuple(b1, 1, 1, 8, 1, 1, 0, true, 8.0, 2),
                        tuple(c1, 1, 3, 2, 0, 0, 2, false, 2.0, 2),
                        tuple(b2, 2, 1, 5, 1, 0, 0, false, 5.0, 1),
                        tuple(a2, 2, 2, 3, 0, 1, 0, false, 3.0, 1));
    }

    @Test
    void 이전_형식의_공지_스냅샷은_새_필드가_null로_읽힌다() {
        noticeRepository.save(new ScoreNotice(true, Instant.now(),
                "[{\"projectId\":1,\"teamName\":\"VOID\",\"averageScore\":234.5,\"scoreCount\":4}]", 1L));

        GetScoreNoticeResponse notice = service.getCurrentNotice();

        assertThat(notice.scores()).singleElement().satisfies(summary -> {
            assertThat(summary.averageScore()).isEqualTo(234.5);
            assertThat(summary.scoreCount()).isEqualTo(4);
            assertThat(summary.grade()).isNull();
            assertThat(summary.rank()).isNull();
            assertThat(summary.totalScore()).isNull();
            assertThat(summary.firstCount()).isNull();
            assertThat(summary.secondCount()).isNull();
            assertThat(summary.thirdCount()).isNull();
            assertThat(summary.isTied()).isNull();
        });
    }

    private AuthenticatedUser admin(Long userId, AdminRole adminRole) {
        return new AuthenticatedUser(userId, "admin" + userId + "@gsm.hs.kr", "관리자", null, Role.ADMIN, adminRole, null, false, null);
    }

    private void saveVote(Long evaluatorId, int grade, Long first, Long second, Long third) {
        LocalDateTime now = LocalDateTime.now();
        Long[] picks = {first, second, third};
        for (int i = 0; i < picks.length; i++) {
            if (picks[i] != null) {
                voteRepository.save(TeacherRankVoteJpaEntity.of(evaluatorId, grade, i + 1, picks[i], now));
            }
        }
    }

    private Long saveProjectWithMember(String teamName, int grade) {
        Project project = projectRepository.save(Project.builder().name(teamName).teamName(teamName).build());
        int seq = studentSeq.incrementAndGet();
        String studentNumber = grade + String.format("%03d", seq);
        Long userId = userRepository.save(new UserEntity("s" + studentNumber + "@gsm.hs.kr", "학생" + seq, studentNumber, Role.USER)).getId();
        memberRepository.save(ProjectMember.builder().project(project).userId(userId).role(ClientRole.LEADER).part("백엔드").build());
        return project.getId();
    }
}
