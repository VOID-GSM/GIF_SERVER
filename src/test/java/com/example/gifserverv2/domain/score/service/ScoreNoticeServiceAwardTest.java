package com.example.gifserverv2.domain.score.service;

import com.example.gifserverv2.global.config.ClockConfig;
import com.example.gifserverv2.domain.award.dto.response.GetAwardWinnerResponse;
import com.example.gifserverv2.domain.award.entity.AwardSettingJpaEntity;
import com.example.gifserverv2.domain.award.entity.AwardType;
import com.example.gifserverv2.domain.award.entity.AwardVoteJpaEntity;
import com.example.gifserverv2.domain.award.repository.AwardSettingJpaRepository;
import com.example.gifserverv2.domain.award.repository.AwardVoteJpaRepository;
import com.example.gifserverv2.domain.award.service.AwardResultService;
import com.example.gifserverv2.domain.award.service.AwardSettingService;
import com.example.gifserverv2.domain.award.service.AwardTieDecisionService;
import com.example.gifserverv2.domain.project.entity.Project;
import com.example.gifserverv2.domain.project.entity.ProjectMember;
import com.example.gifserverv2.domain.project.repository.ProjectMemberRepository;
import com.example.gifserverv2.domain.project.repository.ProjectRepository;
import com.example.gifserverv2.domain.score.dto.response.GetScoreNoticeResponse;
import com.example.gifserverv2.domain.score.entity.ScoreNotice;
import com.example.gifserverv2.domain.award.repository.AwardWinnerSnapshotJpaRepository;
import com.example.gifserverv2.domain.score.entity.TeacherRankVoteJpaEntity;
import com.example.gifserverv2.domain.score.repository.TeacherRankVoteJpaRepository;
import com.example.gifserverv2.domain.user.entity.AdminRole;
import com.example.gifserverv2.global.security.AuthenticatedUser;
import com.example.gifserverv2.domain.score.repository.ScoreNoticeRepository;
import com.example.gifserverv2.domain.user.entity.AccountType;
import com.example.gifserverv2.domain.user.entity.ClientRole;
import com.example.gifserverv2.domain.user.entity.Role;
import com.example.gifserverv2.domain.user.entity.UserEntity;
import com.example.gifserverv2.domain.user.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

@DataJpaTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect"
})
@Import({ScoreNoticeService.class, JudgingWinnerService.class, ScoreNoticeSnapshotReader.class,
        TeacherRankVoteService.class, EvaluationPeriodService.class, ScoreSupport.class,
        AwardResultService.class, AwardSettingService.class, AwardTieDecisionService.class, ClockConfig.class, JacksonAutoConfiguration.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class ScoreNoticeServiceAwardTest {

    @Autowired ScoreNoticeService service;
    @Autowired AwardSettingService awardSettingService;
    @Autowired AwardWinnerSnapshotJpaRepository snapshotRepository;
    @Autowired TeacherRankVoteJpaRepository teacherVoteRepository;
    @Autowired AwardVoteJpaRepository awardVoteRepository;
    @Autowired AwardSettingJpaRepository settingRepository;
    @Autowired ScoreNoticeRepository noticeRepository;
    @Autowired ProjectRepository projectRepository;
    @Autowired ProjectMemberRepository memberRepository;
    @Autowired UserRepository userRepository;

    private final AuthenticatedUser master =
            new AuthenticatedUser(1L, "master@gsm.hs.kr", "선생님", null, Role.ADMIN, AdminRole.MASTER, null, false, null);
    private final AtomicInteger studentSeq = new AtomicInteger();
    private final AtomicLong voterSeq = new AtomicLong(10_000);

    private Long a1;
    private Long b1;
    private Long a2;

    @BeforeEach
    void setUp() {
        a1 = saveProjectWithMember("A팀", 1);
        b1 = saveProjectWithMember("B팀", 1);
        a2 = saveProjectWithMember("2A팀", 2);
        saveProjectWithMember("2B팀", 2);

        votes(AwardType.POPULAR, 1, a1, 3);
        votes(AwardType.POPULAR, 1, b1, 1);
        votes(AwardType.POPULAR, 2, a2, 2);
        votes(AwardType.WORST, 1, a1, 2);
        votes(AwardType.WORST, 1, b1, 2);
    }

    @AfterEach
    void tearDown() {
        awardVoteRepository.deleteAll();
        settingRepository.deleteAll();
        snapshotRepository.deleteAll();
        teacherVoteRepository.deleteAll();
        noticeRepository.deleteAll();
        memberRepository.deleteAll();
        projectRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    void 공개하지_않은_상은_null이고_인기상은_성적_공지가_발행돼야_채운다() {
        GetScoreNoticeResponse hidden = service.getCurrentNotice();
        assertThat(hidden.isPublished()).isFalse();
        assertThat(hidden.popular()).isNull();
        assertThat(hidden.worst()).isNull();

        saveSetting(true, false, false);
        assertThat(service.getCurrentNotice().popular()).isNull();

        publishNotice();
        GetScoreNoticeResponse popularOnly = service.getCurrentNotice();

        assertThat(popularOnly.isPublished()).isTrue();
        assertThat(popularOnly.worst()).isNull();
        assertThat(popularOnly.popular())
                .extracting(GetAwardWinnerResponse::grade, GetAwardWinnerResponse::projectId, GetAwardWinnerResponse::teamName,
                        GetAwardWinnerResponse::logo, GetAwardWinnerResponse::isTied)
                .containsExactly(tuple(1, a1, "A팀", "A팀.png", false), tuple(2, a2, "2A팀", "2A팀.png", false));
    }

    @Test
    void 워스트상_공개는_인기상과_따로_동작하고_동점이면_모두_담는다() {
        saveSetting(false, true, false);

        GetScoreNoticeResponse notice = service.getCurrentNotice();

        assertThat(notice.popular()).isNull();
        assertThat(notice.worst())
                .extracting(GetAwardWinnerResponse::grade, GetAwardWinnerResponse::projectId, GetAwardWinnerResponse::isTied)
                .containsExactly(tuple(1, a1, true), tuple(1, b1, true));
    }

    @Test
    void 득표수_공개가_꺼져_있으면_득표수와_득표율이_null이다() {
        publishNotice();
        saveSetting(true, true, false);
        assertThat(service.getCurrentNotice().popular())
                .allSatisfy(winner -> {
                    assertThat(winner.voteCount()).isNull();
                    assertThat(winner.voteRate()).isNull();
                });

        saveSetting(true, true, true);
        assertThat(service.getCurrentNotice().popular())
                .extracting(GetAwardWinnerResponse::projectId, GetAwardWinnerResponse::voteCount, GetAwardWinnerResponse::voteRate)
                .containsExactly(tuple(a1, 3, 75.0), tuple(a2, 2, 100.0));
    }

    @Test
    void 공지를_발행하면_확정한_인기상을_새_공지의_심사_수상팀을_빼고_다시_확정하고_워스트상은_그대로_둔다() {
        saveSetting(true, true, true);
        awardSettingService.finalizePublishedWinners();
        teacherVote(1L, 1, 2, a1);
        votes(AwardType.WORST, 1, a1, 3);

        service.publish(master);

        GetScoreNoticeResponse notice = service.getCurrentNotice();
        assertThat(notice.popular())
                .extracting(GetAwardWinnerResponse::grade, GetAwardWinnerResponse::projectId, GetAwardWinnerResponse::isTied)
                .containsExactly(tuple(1, b1, false), tuple(2, a2, false));
        assertThat(notice.worst())
                .extracting(GetAwardWinnerResponse::projectId, GetAwardWinnerResponse::voteCount)
                .containsExactly(tuple(a1, 2), tuple(b1, 2));
        assertThat(snapshotRepository.findByTypeOrderByGradeAscProjectIdAsc(AwardType.POPULAR)).hasSize(2);
    }

    @Test
    void 인기상을_공개하지_않았으면_공지를_발행해도_확정하지_않는다() {
        saveSetting(false, false, false);

        service.publish(master);

        assertThat(service.getCurrentNotice().popular()).isNull();
        assertThat(snapshotRepository.count()).isZero();
    }

    private void teacherVote(Long evaluatorId, int grade, int voteRank, Long projectId) {
        teacherVoteRepository.save(TeacherRankVoteJpaEntity.of(evaluatorId, grade, voteRank, projectId, LocalDateTime.now()));
    }

    private void publishNotice() {
        noticeRepository.save(new ScoreNotice(true, Instant.now(), "[]", 1L));
    }

    private void saveSetting(boolean popularPublished, boolean worstPublished, boolean showVoteCount) {
        LocalDateTime now = LocalDateTime.now();
        AwardSettingJpaEntity setting = settingRepository.findById(AwardSettingJpaEntity.SINGLETON_ID)
                .orElseGet(AwardSettingJpaEntity::defaults);
        setting.update(true, true, true, true, now.minusHours(2), now.minusHours(1),
                popularPublished, worstPublished, showVoteCount, 1L, now);
        settingRepository.save(setting);
    }

    private void votes(AwardType type, int grade, Long projectId, int count) {
        LocalDateTime now = LocalDateTime.now();
        for (int i = 0; i < count; i++) {
            awardVoteRepository.save(AwardVoteJpaEntity.of(voterSeq.incrementAndGet(), AccountType.STUDENT, type, grade,
                    projectId, now));
        }
    }

    private Long saveProjectWithMember(String teamName, int grade) {
        Project project = projectRepository.save(Project.builder().name(teamName).teamName(teamName).logo(teamName + ".png").build());
        int seq = studentSeq.incrementAndGet();
        String studentNumber = grade + String.format("%03d", seq);
        Long userId = userRepository.save(new UserEntity("s" + studentNumber + "@gsm.hs.kr", "학생" + seq, studentNumber, Role.USER)).getId();
        memberRepository.save(ProjectMember.builder().project(project).userId(userId).role(ClientRole.LEADER).part("백엔드").build());
        return project.getId();
    }
}
