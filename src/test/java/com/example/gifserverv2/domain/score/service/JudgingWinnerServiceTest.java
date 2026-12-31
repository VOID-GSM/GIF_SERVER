package com.example.gifserverv2.domain.score.service;

import com.example.gifserverv2.domain.project.entity.Project;
import com.example.gifserverv2.domain.project.entity.ProjectMember;
import com.example.gifserverv2.domain.project.repository.ProjectMemberRepository;
import com.example.gifserverv2.domain.project.repository.ProjectRepository;
import com.example.gifserverv2.domain.score.dto.response.GetScoreSummaryResponse;
import com.example.gifserverv2.domain.score.entity.ScoreNotice;
import com.example.gifserverv2.domain.score.entity.TeacherRankVoteJpaEntity;
import com.example.gifserverv2.domain.score.repository.ScoreNoticeRepository;
import com.example.gifserverv2.domain.score.repository.TeacherRankVoteJpaRepository;
import com.example.gifserverv2.domain.user.entity.ClientRole;
import com.example.gifserverv2.domain.user.entity.Role;
import com.example.gifserverv2.domain.user.entity.UserEntity;
import com.example.gifserverv2.domain.user.repository.UserRepository;
import com.example.gifserverv2.global.config.ClockConfig;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect"
})
@Import({JudgingWinnerService.class, ScoreNoticeSnapshotReader.class, TeacherRankVoteService.class,
        EvaluationPeriodService.class, ScoreSupport.class, ClockConfig.class, JacksonAutoConfiguration.class})
class JudgingWinnerServiceTest {

    @Autowired JudgingWinnerService service;
    @Autowired TeacherRankVoteService teacherRankVoteService;
    @Autowired ScoreNoticeRepository noticeRepository;
    @Autowired TeacherRankVoteJpaRepository voteRepository;
    @Autowired ProjectRepository projectRepository;
    @Autowired ProjectMemberRepository memberRepository;
    @Autowired UserRepository userRepository;
    @Autowired ObjectMapper objectMapper;

    private int studentSeq;
    private Long a;
    private Long b;
    private Long c;
    private Long d;
    private Long e;

    @BeforeEach
    void setUp() {
        a = team("A팀", 1);
        b = team("B팀", 1);
        c = team("C팀", 1);
        d = team("D팀", 1);
        e = team("E팀", 1);
    }

    @Test
    void 공지가_없으면_실시간_순위의_1_2_3등이고_공동_3등은_모두_들어간다() {
        vote(1L, 1, 1, a);
        vote(2L, 1, 1, a);
        vote(1L, 1, 2, b);
        vote(2L, 1, 2, b);
        vote(1L, 1, 3, c);
        vote(2L, 1, 3, d);

        assertThat(findWinnerProjectIds(1)).containsExactlyInAnyOrder(a, b, c, d);
    }

    @Test
    void 공동_2등이_둘이면_4등은_들어가지_않는다() {
        vote(1L, 1, 1, a);
        vote(2L, 1, 1, a);
        vote(1L, 1, 2, b);
        vote(2L, 1, 2, c);
        vote(1L, 1, 3, d);

        assertThat(findWinnerProjectIds(1)).containsExactlyInAnyOrder(a, b, c);
    }

    @Test
    void 점수가_0점인_팀은_순위가_3등_안이어도_들어가지_않는다() {
        vote(1L, 1, 1, a);

        assertThat(findWinnerProjectIds(1)).containsExactly(a);
    }

    @Test
    void 표가_하나도_없으면_비어_있다() {
        assertThat(findWinnerProjectIds(1)).isEmpty();
    }

    @Test
    void 공지를_발행한_뒤_표가_바뀌어도_마지막_공지의_순위를_쓴다() throws Exception {
        vote(1L, 1, 1, e);
        notice(Instant.now().minusSeconds(60), List.of(summary(d, 1, 1, 9)));
        notice(Instant.now(), List.of(summary(a, 1, 1, 9), summary(b, 1, 2, 5), summary(c, 1, 3, 1),
                summary(d, 1, 3, 1), summary(e, 1, 5, 0)));

        assertThat(findWinnerProjectIds(1)).containsExactlyInAnyOrder(a, b, c, d);
    }

    @Test
    void 공지에_그_학년_순위가_없으면_실시간_순위를_쓴다() throws Exception {
        Long second = team("2A팀", 2);
        vote(1L, 2, 1, second);
        notice(Instant.now(), List.of(summary(a, 1, 1, 9)));

        assertThat(findWinnerProjectIds(1)).containsExactly(a);
        assertThat(findWinnerProjectIds(2)).containsExactly(second);
    }

    @Test
    void 순위가_없는_이전_형식_공지면_실시간_순위를_쓴다() {
        vote(1L, 1, 1, b);
        noticeRepository.save(new ScoreNotice(true, Instant.now(),
                "[{\"projectId\":" + a + ",\"teamName\":\"A팀\",\"averageScore\":90.0,\"scoreCount\":3}]", 1L));

        assertThat(findWinnerProjectIds(1)).containsExactly(b);
    }

    @Test
    void 공지_뒤에_들어온_팀은_실시간_순위가_높아도_다시_공지하기_전까지_들어가지_않는다() throws Exception {
        notice(Instant.now(), List.of(summary(a, 1, 1, 9), summary(b, 1, 2, 5)));
        Long late = team("늦은팀", 1);
        vote(1L, 1, 1, late);

        assertThat(findWinnerProjectIds(1)).containsExactlyInAnyOrder(a, b);
    }

    @Test
    void 공지를_읽을_수_없으면_실시간_순위를_쓴다() {
        vote(1L, 1, 1, b);
        noticeRepository.save(new ScoreNotice(true, Instant.now(), "{broken", 1L));

        assertThat(findWinnerProjectIds(1)).containsExactly(b);
    }

    private Set<Long> findWinnerProjectIds(int grade) {
        return service.findWinnerProjectIds(grade, service.findAnnouncedRanking(),
                projectRepository.findByGrade(grade), teacherRankVoteService.tallyByProject(grade));
    }

    private void notice(Instant publishedAt, List<GetScoreSummaryResponse> summaries) throws Exception {
        noticeRepository.save(new ScoreNotice(true, publishedAt, objectMapper.writeValueAsString(summaries), 1L));
    }

    private static GetScoreSummaryResponse summary(Long projectId, int grade, int rank, int totalScore) {
        return new GetScoreSummaryResponse(projectId, "팀" + projectId, totalScore, 1, grade, rank, totalScore,
                0, 0, 0, false);
    }

    private void vote(Long evaluatorId, int grade, int voteRank, Long projectId) {
        voteRepository.save(TeacherRankVoteJpaEntity.of(evaluatorId, grade, voteRank, projectId, LocalDateTime.now()));
    }

    private Long team(String teamName, int grade) {
        Project project = projectRepository.save(Project.builder().name(teamName).teamName(teamName).build());
        String studentNumber = grade + String.format("%03d", ++studentSeq);
        Long userId = userRepository.save(
                new UserEntity("s" + studentNumber + "@gsm.hs.kr", "학생" + studentSeq, studentNumber, Role.USER)).getId();
        memberRepository.save(ProjectMember.builder().project(project).userId(userId).role(ClientRole.LEADER).part("백엔드").build());
        return project.getId();
    }
}
