package com.example.gifserverv2.domain.award.service;

import com.example.gifserverv2.global.config.ClockConfig;
import com.example.gifserverv2.domain.award.dto.request.CreateAwardWinnerRequest;
import com.example.gifserverv2.domain.award.dto.request.PatchAwardSettingRequest;
import com.example.gifserverv2.domain.award.dto.response.GetAwardResultEntryResponse;
import com.example.gifserverv2.domain.award.dto.response.GetAwardResultResponse;
import com.example.gifserverv2.domain.award.dto.response.GetAwardWinnerResponse;
import com.example.gifserverv2.domain.award.dto.response.GetAwardWinnersResponse;
import com.example.gifserverv2.domain.award.entity.AwardSettingJpaEntity;
import com.example.gifserverv2.domain.award.entity.AwardType;
import com.example.gifserverv2.domain.award.entity.AwardVoteJpaEntity;
import com.example.gifserverv2.domain.award.repository.AwardSettingJpaRepository;
import com.example.gifserverv2.domain.award.repository.AwardTieDecisionJpaRepository;
import com.example.gifserverv2.domain.award.repository.AwardWinnerSnapshotJpaRepository;
import com.example.gifserverv2.domain.award.repository.AwardVoteJpaRepository;
import com.example.gifserverv2.domain.award.service.AwardTestFixture.Team;
import com.example.gifserverv2.domain.project.repository.ProjectMemberRepository;
import com.example.gifserverv2.domain.project.repository.ProjectRepository;
import com.example.gifserverv2.domain.score.entity.ScoreNotice;
import com.example.gifserverv2.domain.score.entity.TeacherRankVoteJpaEntity;
import com.example.gifserverv2.domain.score.repository.ScoreNoticeRepository;
import com.example.gifserverv2.domain.score.repository.TeacherRankVoteJpaRepository;
import com.example.gifserverv2.domain.score.service.EvaluationPeriodService;
import com.example.gifserverv2.domain.score.service.ScoreSupport;
import com.example.gifserverv2.domain.score.service.JudgingWinnerService;
import com.example.gifserverv2.domain.score.service.ScoreNoticeSnapshotReader;
import com.example.gifserverv2.domain.score.service.TeacherRankVoteService;
import com.example.gifserverv2.domain.user.entity.AccountType;
import com.example.gifserverv2.domain.user.entity.AdminRole;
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
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import static com.example.gifserverv2.domain.award.service.AwardTestFixture.assertAwardError;
import static com.example.gifserverv2.domain.award.service.AwardTestFixture.teacher;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

@DataJpaTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect"
})
@Import({JudgingWinnerService.class, ScoreNoticeSnapshotReader.class, JacksonAutoConfiguration.class,
        AwardResultService.class, AwardSettingService.class, AwardTieDecisionService.class, ClockConfig.class, TeacherRankVoteService.class,
        EvaluationPeriodService.class, ScoreSupport.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class AwardResultServiceTest {

    @Autowired AwardResultService service;
    @Autowired AwardVoteJpaRepository voteRepository;
    @Autowired AwardSettingJpaRepository settingRepository;
    @Autowired AwardWinnerSnapshotJpaRepository snapshotRepository;
    @Autowired AwardTieDecisionJpaRepository tieDecisionRepository;
    @Autowired AwardTieDecisionService tieDecisionService;
    @Autowired AwardSettingService settingService;
    @Autowired TeacherRankVoteJpaRepository teacherVoteRepository;
    @Autowired ProjectRepository projectRepository;
    @Autowired ProjectMemberRepository memberRepository;
    @Autowired UserRepository userRepository;
    @Autowired ScoreNoticeRepository noticeRepository;
    @Autowired PlatformTransactionManager transactionManager;

    private final AuthenticatedUser admin = teacher(1L, AdminRole.MASTER);
    private final AtomicLong voterSeq = new AtomicLong(10_000);

    private AwardTestFixture fixture;
    private Team a;
    private Team b;
    private Team c;
    private Team d2;

    @BeforeEach
    void setUp() {
        fixture = new AwardTestFixture(projectRepository, memberRepository, userRepository, settingRepository);
        a = fixture.team("A팀", 1);
        b = fixture.team("B팀", 1);
        c = fixture.team("C팀", 1);
        d2 = fixture.team("2D팀", 2);
        LocalDateTime now = LocalDateTime.now();
        fixture.saveSetting(true, true, true, true, now.minusHours(2), now.minusHours(1), false, false, false);
    }

    @AfterEach
    void tearDown() {
        voteRepository.deleteAll();
        teacherVoteRepository.deleteAll();
        settingRepository.deleteAll();
        snapshotRepository.deleteAll();
        tieDecisionRepository.deleteAll();
        noticeRepository.deleteAll();
        memberRepository.deleteAll();
        projectRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    void 인기상_득표_동점은_선생님_심사_총점으로_가르고_심사로_결정됐다고_표시한다() {
        votes(AwardType.POPULAR, 1, a.projectId(), 2, AccountType.STUDENT);
        votes(AwardType.POPULAR, 1, b.projectId(), 2, AccountType.STUDENT);
        votes(AwardType.POPULAR, 1, c.projectId(), 1, AccountType.STUDENT);
        judgeOtherTeamsAsTop3();
        teacherVote(1L, 1, 1, b.projectId());

        GetAwardResultResponse result = service.getResult(admin, AwardType.POPULAR, 1);

        assertThat(result.winnerProjectIds()).containsExactly(b.projectId());
        assertThat(result.decidedByJudging()).isTrue();
        assertThat(result.totalVotes()).isEqualTo(5);
        assertThat(result.entries()).filteredOn(entry -> entry.voteCount() > 0)
                .extracting(GetAwardResultEntryResponse::rank, GetAwardResultEntryResponse::projectId,
                        GetAwardResultEntryResponse::voteCount, GetAwardResultEntryResponse::isWinner,
                        GetAwardResultEntryResponse::isTied, GetAwardResultEntryResponse::judgingTotalScore)
                .containsExactly(
                        tuple(1, b.projectId(), 2, true, false, 5),
                        tuple(2, a.projectId(), 2, false, false, 0),
                        tuple(3, c.projectId(), 1, false, false, 0));
    }

    @Test
    void 득표와_심사_총점이_같으면_1등_표_수로_가른다() {
        votes(AwardType.POPULAR, 1, a.projectId(), 2, AccountType.STUDENT);
        votes(AwardType.POPULAR, 1, b.projectId(), 2, AccountType.STUDENT);
        judgeOtherTeamsAsTop3();
        teacherVote(1L, 1, 1, a.projectId());
        teacherVote(2L, 1, 2, b.projectId());
        teacherVote(3L, 1, 3, b.projectId());
        teacherVote(4L, 1, 3, b.projectId());

        GetAwardResultResponse result = service.getResult(admin, AwardType.POPULAR, 1);

        assertThat(result.winnerProjectIds()).containsExactly(a.projectId());
        assertThat(result.decidedByJudging()).isTrue();
        assertThat(result.entries()).first().satisfies(entry -> {
            assertThat(entry.judgingTotalScore()).isEqualTo(5);
            assertThat(entry.judgingFirstCount()).isEqualTo(1);
            assertThat(entry.judgingSecondCount()).isZero();
        });
    }

    @Test
    void 득표와_심사_결과가_모두_같으면_공동_수상이고_심사로_결정된_것이_아니다() {
        votes(AwardType.POPULAR, 1, a.projectId(), 1, AccountType.STUDENT);
        votes(AwardType.POPULAR, 1, b.projectId(), 1, AccountType.STUDENT);

        GetAwardResultResponse result = service.getResult(admin, AwardType.POPULAR, 1);

        assertThat(result.winnerProjectIds()).containsExactly(a.projectId(), b.projectId());
        assertThat(result.decidedByJudging()).isFalse();
        assertThat(result.entries())
                .extracting(GetAwardResultEntryResponse::rank, GetAwardResultEntryResponse::isTied, GetAwardResultEntryResponse::isWinner)
                .containsExactly(tuple(1, true, true), tuple(1, true, true), tuple(3, false, false));
    }

    @Test
    void 단독_최다_득표는_심사로_결정된_것이_아니다() {
        votes(AwardType.POPULAR, 1, a.projectId(), 3, AccountType.STUDENT);
        votes(AwardType.POPULAR, 1, b.projectId(), 1, AccountType.STUDENT);
        judgeOtherTeamsAsTop3();
        teacherVote(1L, 1, 1, b.projectId());

        GetAwardResultResponse result = service.getResult(admin, AwardType.POPULAR, 1);

        assertThat(result.winnerProjectIds()).containsExactly(a.projectId());
        assertThat(result.decidedByJudging()).isFalse();
    }

    @Test
    void 워스트상_득표_동점은_심사_결과와_상관없이_모두_수상한다() {
        votes(AwardType.WORST, 1, a.projectId(), 2, AccountType.STUDENT);
        votes(AwardType.WORST, 1, b.projectId(), 2, AccountType.TEACHER);
        votes(AwardType.WORST, 1, c.projectId(), 1, AccountType.EXTERNAL);
        teacherVote(1L, 1, 1, a.projectId());

        GetAwardResultResponse result = service.getResult(admin, AwardType.WORST, 1);

        assertThat(result.winnerProjectIds()).containsExactly(a.projectId(), b.projectId());
        assertThat(result.decidedByJudging()).isFalse();
        assertThat(result.entries())
                .extracting(GetAwardResultEntryResponse::rank, GetAwardResultEntryResponse::projectId,
                        GetAwardResultEntryResponse::isTied, GetAwardResultEntryResponse::judgingTotalScore,
                        GetAwardResultEntryResponse::judgingFirstCount, GetAwardResultEntryResponse::judgingSecondCount)
                .containsExactly(
                        tuple(1, a.projectId(), true, null, null, null),
                        tuple(1, b.projectId(), true, null, null, null),
                        tuple(3, c.projectId(), false, null, null, null));
    }

    @Test
    void 표가_없으면_수상팀이_없고_득표율은_0이다() {
        GetAwardResultResponse result = service.getResult(admin, AwardType.POPULAR, 1);

        assertThat(result.totalVotes()).isZero();
        assertThat(result.winnerProjectIds()).isEmpty();
        assertThat(result.decidedByJudging()).isFalse();
        assertThat(result.entries()).hasSize(3)
                .allSatisfy(entry -> {
                    assertThat(entry.voteRate()).isEqualTo(0.0);
                    assertThat(entry.isWinner()).isFalse();
                });
    }

    @Test
    void 득표율은_소수_첫째_자리에서_반올림하고_학년에서_빠진_팀의_표는_무시한다() {
        votes(AwardType.POPULAR, 1, a.projectId(), 2, AccountType.STUDENT);
        votes(AwardType.POPULAR, 1, b.projectId(), 1, AccountType.STUDENT);
        votes(AwardType.POPULAR, 1, d2.projectId(), 4, AccountType.STUDENT);

        GetAwardResultResponse result = service.getResult(admin, AwardType.POPULAR, 1);

        assertThat(result.totalVotes()).isEqualTo(3);
        assertThat(result.entries())
                .extracting(GetAwardResultEntryResponse::projectId, GetAwardResultEntryResponse::voteRate)
                .containsExactly(tuple(a.projectId(), 66.7), tuple(b.projectId(), 33.3), tuple(c.projectId(), 0.0));
    }

    @Test
    void 투표자_유형을_꺼도_이미_받은_표는_센다() {
        votes(AwardType.POPULAR, 1, a.projectId(), 2, AccountType.STUDENT);
        votes(AwardType.POPULAR, 1, b.projectId(), 3, AccountType.TEACHER);

        fixture.saveSetting(false, false, false, true, null, null, false, false, false);
        GetAwardResultResponse result = service.getResult(admin, AwardType.POPULAR, 1);

        assertThat(result.totalVotes()).isEqualTo(5);
        assertThat(result.winnerProjectIds()).containsExactly(b.projectId());
    }

    @Test
    void MASTER가_아닌_관리자는_인기상과_워스트상_결과를_볼_수_없다() {
        votes(AwardType.POPULAR, 1, a.projectId(), 2, AccountType.STUDENT);

        for (AdminRole adminRole : Arrays.asList(AdminRole.MAJOR_TEACHER, AdminRole.GENERAL_TEACHER, AdminRole.VOID, null)) {
            for (AwardType type : AwardType.values()) {
                assertAwardError(() -> service.getResult(teacher(5L, adminRole), type, 1),
                        HttpStatus.FORBIDDEN, "RESULT_FORBIDDEN");
            }
        }
    }

    @Test
    void 잘못된_학년은_400이다() {
        assertAwardError(() -> service.getResult(admin, AwardType.POPULAR, 3),
                HttpStatus.BAD_REQUEST, "INVALID_GRADE");
    }

    @Test
    void 공개된_수상팀은_공개하지_않은_상이면_null이다() {
        votes(AwardType.POPULAR, 1, a.projectId(), 1, AccountType.EXTERNAL);
        noticeRepository.save(new ScoreNotice(true, Instant.now(), "[]", 1L));

        GetAwardWinnersResponse winners = service.getPublicWinners();

        assertThat(winners.popular()).isNull();
        assertThat(winners.worst()).isNull();
    }

    @Test
    void 공개된_인기상은_성적_공지_발행_전에는_null이고_발행_후에는_수상팀만_보인다() {
        LocalDateTime now = LocalDateTime.now();
        fixture.saveSetting(true, true, true, true, now.minusHours(2), now.minusHours(1), true, false, true);
        votes(AwardType.POPULAR, 1, a.projectId(), 2, AccountType.EXTERNAL);
        votes(AwardType.POPULAR, 1, b.projectId(), 1, AccountType.STUDENT);
        votes(AwardType.POPULAR, 2, d2.projectId(), 1, AccountType.TEACHER);

        assertThat(service.getPublicWinners().popular()).isNull();

        noticeRepository.save(new ScoreNotice(true, Instant.now(), "[]", 1L));

        assertThat(service.getPublicWinners().popular())
                .extracting(GetAwardWinnerResponse::grade, GetAwardWinnerResponse::projectId,
                        GetAwardWinnerResponse::voteCount, GetAwardWinnerResponse::voteRate)
                .containsExactly(
                        tuple(1, a.projectId(), 2, 66.7),
                        tuple(2, d2.projectId(), 1, 100.0));
    }

    @Test
    void 공개된_워스트상은_성적_공지_없이도_보이고_득표수_공개가_꺼지면_득표수는_null이다() {
        LocalDateTime now = LocalDateTime.now();
        fixture.saveSetting(true, true, true, true, now.minusHours(2), now.minusHours(1), false, true, false);
        votes(AwardType.WORST, 1, c.projectId(), 1, AccountType.STUDENT);

        GetAwardWinnersResponse winners = service.getPublicWinners();

        assertThat(winners.popular()).isNull();
        assertThat(winners.worst())
                .extracting(GetAwardWinnerResponse::projectId, GetAwardWinnerResponse::voteCount,
                        GetAwardWinnerResponse::voteRate)
                .containsExactly(tuple(c.projectId(), null, null));
    }

    @Test
    void 공개한_뒤_순위_투표를_바꿔도_공개된_수상팀이_그대로다() {
        votes(AwardType.POPULAR, 1, a.projectId(), 2, AccountType.STUDENT);
        votes(AwardType.POPULAR, 1, b.projectId(), 2, AccountType.STUDENT);
        judgeOtherTeamsAsTop3();
        teacherVote(1L, 1, 1, a.projectId());
        publish(true);

        teacherVote(2L, 1, 1, b.projectId());
        teacherVote(3L, 1, 1, b.projectId());

        assertThat(service.getResult(admin, AwardType.POPULAR, 1).winnerProjectIds()).containsExactly(a.projectId());
        assertThat(service.getPublishedWinners(AwardType.POPULAR))
                .extracting(GetAwardWinnerResponse::grade, GetAwardWinnerResponse::projectId,
                        GetAwardWinnerResponse::name, GetAwardWinnerResponse::voteCount, GetAwardWinnerResponse::isTied)
                .containsExactly(tuple(1, a.projectId(), "A팀프로젝트", null, false));
    }

    @Test
    void 확정한_수상팀이_있으면_결과의_수상팀_동점_팀_수상_표시가_모두_확정한_수상팀을_따른다() {
        votes(AwardType.POPULAR, 1, a.projectId(), 2, AccountType.STUDENT);
        votes(AwardType.POPULAR, 1, b.projectId(), 2, AccountType.STUDENT);
        publish(true);
        judgeOtherTeamsAsTop3();
        teacherVote(1L, 1, 1, a.projectId());

        GetAwardResultResponse result = service.getResult(admin, AwardType.POPULAR, 1);
        assertThat(result.winnerProjectIds()).containsExactly(a.projectId(), b.projectId());
        assertThat(result.tiedProjectIds()).containsExactly(a.projectId(), b.projectId());
        assertThat(result.entries()).filteredOn(GetAwardResultEntryResponse::isWinner)
                .extracting(GetAwardResultEntryResponse::projectId)
                .containsExactlyInAnyOrder(a.projectId(), b.projectId());

        GetAwardResultResponse decided = decide(AwardType.POPULAR, 1, b.projectId());
        assertThat(decided.winnerProjectIds()).containsExactly(b.projectId());
        assertThat(decided.entries()).filteredOn(GetAwardResultEntryResponse::isWinner)
                .extracting(GetAwardResultEntryResponse::projectId).containsExactly(b.projectId());
        assertThat(publishedProjectIds()).containsExactly(b.projectId());
    }

    @Test
    void 공개한_뒤_득표수_공개를_켜면_공개할_때의_득표수를_보여준다() {
        votes(AwardType.POPULAR, 1, a.projectId(), 3, AccountType.STUDENT);
        votes(AwardType.POPULAR, 1, b.projectId(), 1, AccountType.STUDENT);
        publish(true);
        votes(AwardType.POPULAR, 1, b.projectId(), 5, AccountType.STUDENT);

        settingService.patchSettings(admin, new PatchAwardSettingRequest(null, null, null, null,
                null, null, null, null, true));

        assertThat(service.getPublishedWinners(AwardType.POPULAR))
                .extracting(GetAwardWinnerResponse::projectId, GetAwardWinnerResponse::voteCount,
                        GetAwardWinnerResponse::voteRate)
                .containsExactly(tuple(a.projectId(), 3, 75.0));
    }

    @Test
    void 공개를_끄면_저장한_수상팀을_지우고_다시_공개하면_그때_값으로_저장한다() {
        votes(AwardType.POPULAR, 1, a.projectId(), 2, AccountType.STUDENT);
        votes(AwardType.POPULAR, 1, b.projectId(), 2, AccountType.STUDENT);
        judgeOtherTeamsAsTop3();
        teacherVote(1L, 1, 1, a.projectId());
        publish(true);

        publish(false);
        assertThat(snapshotRepository.count()).isZero();
        assertThat(service.getPublishedWinners(AwardType.POPULAR)).isNull();

        teacherVote(2L, 1, 1, b.projectId());
        teacherVote(3L, 1, 1, b.projectId());
        publish(true);

        assertThat(service.getPublishedWinners(AwardType.POPULAR))
                .extracting(GetAwardWinnerResponse::projectId)
                .containsExactly(b.projectId());
    }

    @Test
    void 투표_중에_공개하면_실시간_1위를_보여주고_투표가_끝나면_확정한다() {
        LocalDateTime now = LocalDateTime.now();
        period(now.minusHours(1), now.plusHours(1));
        publish(true);
        assertThat(service.getPublishedWinners(AwardType.POPULAR)).isEmpty();

        votes(AwardType.POPULAR, 1, a.projectId(), 1, AccountType.STUDENT);
        settingService.finalizePublishedWinners();
        assertThat(publishedProjectIds()).containsExactly(a.projectId());

        votes(AwardType.POPULAR, 1, b.projectId(), 2, AccountType.STUDENT);
        assertThat(publishedProjectIds()).containsExactly(b.projectId());
        assertThat(snapshotRepository.count()).isZero();

        endVotingWithoutPatch(now.minusMinutes(1));
        settingService.finalizePublishedWinners();
        assertThat(snapshotRepository.count()).isEqualTo(1);

        votes(AwardType.POPULAR, 1, a.projectId(), 5, AccountType.STUDENT);
        settingService.finalizePublishedWinners();
        assertThat(publishedProjectIds()).containsExactly(b.projectId());
    }

    @Test
    void 확정한_뒤_종료_시각을_미래로_옮기면_다시_실시간으로_보여준다() {
        votes(AwardType.POPULAR, 1, a.projectId(), 1, AccountType.STUDENT);
        publish(true);
        assertThat(snapshotRepository.count()).isEqualTo(1);

        period(null, LocalDateTime.now().plusHours(1));
        votes(AwardType.POPULAR, 1, b.projectId(), 2, AccountType.STUDENT);

        assertThat(snapshotRepository.count()).isZero();
        assertThat(publishedProjectIds()).containsExactly(b.projectId());
    }

    @Test
    void 투표_종료_직후에_공개하면_유예가_지날_때까지_확정하지_않고_늦게_저장된_표도_센다() {
        LocalDateTime now = LocalDateTime.now();
        votes(AwardType.POPULAR, 1, a.projectId(), 2, AccountType.STUDENT);
        votes(AwardType.POPULAR, 1, b.projectId(), 1, AccountType.STUDENT);
        endVotingWithoutPatch(now.minusSeconds(5));

        publish(true);
        settingService.finalizePublishedWinners();
        assertThat(snapshotRepository.count()).isZero();

        votes(AwardType.POPULAR, 1, b.projectId(), 2, AccountType.STUDENT);
        assertThat(publishedProjectIds()).containsExactly(b.projectId());

        endVotingWithoutPatch(now.minusMinutes(1));
        settingService.finalizePublishedWinners();
        assertThat(snapshotRepository.count()).isEqualTo(1);
        assertThat(publishedProjectIds()).containsExactly(b.projectId());
    }

    @Test
    void 확정할지_먼저_읽은_뒤_비공개로_바뀌면_확정하지_않고_바뀐_설정을_덮어쓰지_않는다() {
        LocalDateTime now = LocalDateTime.now();
        votes(AwardType.POPULAR, 1, a.projectId(), 1, AccountType.STUDENT);
        period(now.minusHours(1), now.plusHours(1));
        publish(true);
        endVotingWithoutPatch(now.minusMinutes(1));

        TransactionTemplate outer = new TransactionTemplate(transactionManager);
        TransactionTemplate inner = new TransactionTemplate(transactionManager);
        inner.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        outer.executeWithoutResult(status -> {
            assertThat(settingRepository.findById(AwardSettingJpaEntity.SINGLETON_ID)).isPresent();
            inner.executeWithoutResult(innerStatus -> publish(false));
            settingService.finalizePublishedWinners();
        });

        AwardSettingJpaEntity setting = settingRepository.findAll().get(0);
        assertThat(setting.isPublished(AwardType.POPULAR)).isFalse();
        assertThat(setting.isWinnerFinalized(AwardType.POPULAR)).isFalse();
        assertThat(snapshotRepository.count()).isZero();
    }

    @Test
    void 수상팀이_0팀이어도_확정하면_그_뒤에_들어온_표로_다시_계산하지_않는다() {
        publish(true);
        assertThat(settingRepository.findAll().get(0).isWinnerFinalized(AwardType.POPULAR)).isTrue();
        assertThat(snapshotRepository.count()).isZero();

        votes(AwardType.POPULAR, 1, a.projectId(), 1, AccountType.STUDENT);
        settingService.finalizePublishedWinners();

        assertThat(service.getPublishedWinners(AwardType.POPULAR)).isEmpty();
        assertThat(snapshotRepository.count()).isZero();
    }

    @Test
    void 확정_시각_없이_남은_수상팀은_확정으로_보지_않고_스케줄러가_지금_값으로_다시_확정한다() {
        votes(AwardType.POPULAR, 1, a.projectId(), 1, AccountType.STUDENT);
        publish(true);
        AwardSettingJpaEntity setting = settingRepository.findAll().get(0);
        setting.clearWinnerFinalized(AwardType.POPULAR);
        settingRepository.save(setting);

        votes(AwardType.POPULAR, 1, b.projectId(), 2, AccountType.STUDENT);
        assertThat(publishedProjectIds()).containsExactly(b.projectId());

        settingService.finalizePublishedWinners();
        assertThat(settingRepository.findAll().get(0).isWinnerFinalized(AwardType.POPULAR)).isTrue();
        assertThat(snapshotRepository.findAll()).singleElement()
                .satisfies(winner -> assertThat(winner.getProjectId()).isEqualTo(b.projectId()));
        assertThat(publishedProjectIds()).containsExactly(b.projectId());
    }

    @Test
    void 수상팀_0팀으로_확정한_뒤_동점이_생겨도_결과와_동점_팀은_확정한_빈_목록을_따른다() {
        publish(true);
        assertThat(settingRepository.findAll().get(0).isWinnerFinalized(AwardType.POPULAR)).isTrue();
        votes(AwardType.POPULAR, 1, a.projectId(), 1, AccountType.STUDENT);
        votes(AwardType.POPULAR, 1, b.projectId(), 1, AccountType.STUDENT);
        assertThat(service.rank(AwardType.POPULAR, 1).winnerProjectIds()).containsExactly(a.projectId(), b.projectId());

        GetAwardResultResponse result = service.getResult(admin, AwardType.POPULAR, 1);
        assertThat(result.winnerProjectIds()).isEmpty();
        assertThat(result.tiedProjectIds()).isEmpty();
        assertThat(result.entries()).noneMatch(GetAwardResultEntryResponse::isWinner);

        AwardRanking ranking = service.rank(AwardType.POPULAR, 1);
        AwardResultService.BaseWinners baseWinners =
                service.findBaseWinners(service.loadSettingOrDefault(), AwardType.POPULAR, 1, ranking);
        assertThat(baseWinners.projectIds()).isEmpty();
        assertThat(baseWinners.tiedProjectIds()).isEmpty();
        assertAwardError(() -> decide(AwardType.POPULAR, 1, a.projectId()), HttpStatus.CONFLICT, "NOT_TIED");
    }

    @Test
    void 확정한_뒤_종료_시각을_유예_안쪽_과거로_고쳐도_확정한_수상팀이_그대로다() {
        votes(AwardType.POPULAR, 1, a.projectId(), 1, AccountType.STUDENT);
        publish(true);
        LocalDateTime finalizedAt = settingRepository.findAll().get(0).getPopularFinalizedAt();
        assertThat(finalizedAt).isNotNull();

        period(null, LocalDateTime.now().minusSeconds(10));
        votes(AwardType.POPULAR, 1, b.projectId(), 2, AccountType.STUDENT);
        settingService.finalizePublishedWinners();

        assertThat(settingRepository.findAll().get(0).getPopularFinalizedAt()).isEqualTo(finalizedAt);
        assertThat(snapshotRepository.findAll()).singleElement()
                .satisfies(winner -> assertThat(winner.getProjectId()).isEqualTo(a.projectId()));
        assertThat(publishedProjectIds()).containsExactly(a.projectId());
        assertThat(service.getResult(admin, AwardType.POPULAR, 1).winnerProjectIds()).containsExactly(a.projectId());
    }

    @Test
    void 확정하기_전에_종료_시각을_유예_안쪽_과거로_고치면_확정하지_않고_유예가_지나면_스케줄러가_확정한다() {
        LocalDateTime now = LocalDateTime.now();
        period(now.minusHours(1), now.plusHours(1));
        publish(true);
        votes(AwardType.POPULAR, 1, a.projectId(), 1, AccountType.STUDENT);

        period(null, LocalDateTime.now().minusSeconds(10));

        assertThat(settingRepository.findAll().get(0).isWinnerFinalized(AwardType.POPULAR)).isFalse();
        assertThat(snapshotRepository.count()).isZero();
        votes(AwardType.POPULAR, 1, b.projectId(), 2, AccountType.STUDENT);
        assertThat(publishedProjectIds()).containsExactly(b.projectId());

        endVotingWithoutPatch(now.minusMinutes(1));
        settingService.finalizePublishedWinners();
        assertThat(settingRepository.findAll().get(0).isWinnerFinalized(AwardType.POPULAR)).isTrue();
        votes(AwardType.POPULAR, 1, a.projectId(), 5, AccountType.STUDENT);
        assertThat(publishedProjectIds()).containsExactly(b.projectId());
    }

    @Test
    void 확정한_뒤_비공개로_바꾸거나_종료_시각을_미래로_옮기면_확정한_수상팀과_확정_시각을_지운다() {
        votes(AwardType.POPULAR, 1, a.projectId(), 1, AccountType.STUDENT);
        publish(true);
        period(null, LocalDateTime.now().minusSeconds(10));
        assertThat(snapshotRepository.count()).isEqualTo(1);

        publish(false);
        assertThat(settingRepository.findAll().get(0).isWinnerFinalized(AwardType.POPULAR)).isFalse();
        assertThat(snapshotRepository.count()).isZero();

        period(null, LocalDateTime.now().minusHours(1));
        publish(true);
        assertThat(snapshotRepository.count()).isEqualTo(1);

        period(null, LocalDateTime.now().plusHours(1));
        assertThat(settingRepository.findAll().get(0).isWinnerFinalized(AwardType.POPULAR)).isFalse();
        assertThat(snapshotRepository.count()).isZero();
    }

    @Test
    void 공개하지_않은_상은_투표가_끝나도_확정하지_않는다() {
        votes(AwardType.POPULAR, 1, a.projectId(), 1, AccountType.STUDENT);

        settingService.finalizePublishedWinners();

        assertThat(snapshotRepository.count()).isZero();
    }

    @Test
    void 공개한_뒤_동점_수상팀을_정하고_바꾸고_취소하면_공개된_수상팀에_바로_반영된다() {
        votes(AwardType.POPULAR, 1, a.projectId(), 2, AccountType.STUDENT);
        votes(AwardType.POPULAR, 1, b.projectId(), 2, AccountType.STUDENT);
        votes(AwardType.POPULAR, 2, d2.projectId(), 1, AccountType.STUDENT);
        publish(true);
        assertThat(publishedProjectIds()).containsExactly(a.projectId(), b.projectId(), d2.projectId());

        decide(AwardType.POPULAR, 1, a.projectId());
        GetAwardResultResponse decided = decide(AwardType.POPULAR, 1, b.projectId());

        assertThat(decided.winnerProjectIds()).containsExactly(b.projectId());
        assertThat(decided.tiedProjectIds()).containsExactly(a.projectId(), b.projectId());
        assertThat(decided.decidedProjectId()).isEqualTo(b.projectId());
        assertThat(decided.entries()).filteredOn(GetAwardResultEntryResponse::isWinner)
                .extracting(GetAwardResultEntryResponse::projectId).containsExactly(b.projectId());
        assertThat(tieDecisionRepository.count()).isEqualTo(1);
        assertThat(service.getPublishedWinners(AwardType.POPULAR))
                .extracting(GetAwardWinnerResponse::projectId, GetAwardWinnerResponse::isTied)
                .containsExactly(tuple(b.projectId(), false), tuple(d2.projectId(), false));

        tieDecisionService.cancelDecision(admin, AwardType.POPULAR, 1);
        assertThat(publishedProjectIds()).containsExactly(a.projectId(), b.projectId(), d2.projectId());
        assertThat(service.getResult(admin, AwardType.POPULAR, 1).decidedProjectId()).isNull();
    }

    @Test
    void 워스트상_동점을_공개_전에_정하면_공개할_때_그_팀만_보인다() {
        votes(AwardType.WORST, 1, a.projectId(), 1, AccountType.STUDENT);
        votes(AwardType.WORST, 1, b.projectId(), 1, AccountType.STUDENT);
        decide(AwardType.WORST, 1, a.projectId());

        settingService.patchSettings(admin, new PatchAwardSettingRequest(null, null, null, null,
                null, null, null, true, null));

        assertThat(service.getPublishedWinners(AwardType.WORST))
                .extracting(GetAwardWinnerResponse::projectId).containsExactly(a.projectId());
    }

    @Test
    void 동점이_아니거나_동점_팀이_아니면_수상팀을_정할_수_없다() {
        votes(AwardType.POPULAR, 1, a.projectId(), 2, AccountType.STUDENT);
        votes(AwardType.POPULAR, 1, b.projectId(), 2, AccountType.STUDENT);
        assertAwardError(() -> decide(AwardType.POPULAR, 1, c.projectId()), HttpStatus.BAD_REQUEST, "PROJECT_NOT_TIED");
        assertAwardError(() -> decide(AwardType.WORST, 1, a.projectId()), HttpStatus.CONFLICT, "NOT_TIED");

        judgeOtherTeamsAsTop3();
        teacherVote(1L, 1, 1, b.projectId());
        assertAwardError(() -> decide(AwardType.POPULAR, 1, a.projectId()), HttpStatus.CONFLICT, "NOT_TIED");
        assertThat(tieDecisionRepository.count()).isZero();
    }

    @Test
    void 정한_뒤_심사_결과로_동점이_풀리면_정한_팀을_적용하지_않는다() {
        votes(AwardType.POPULAR, 1, a.projectId(), 2, AccountType.STUDENT);
        votes(AwardType.POPULAR, 1, b.projectId(), 2, AccountType.STUDENT);
        decide(AwardType.POPULAR, 1, a.projectId());

        judgeOtherTeamsAsTop3();
        teacherVote(1L, 1, 1, b.projectId());

        GetAwardResultResponse result = service.getResult(admin, AwardType.POPULAR, 1);
        assertThat(result.winnerProjectIds()).containsExactly(b.projectId());
        assertThat(result.decidedProjectId()).isNull();
    }

    @Test
    void 투표가_끝나기_전에는_정할_수_없고_투표를_다시_열면_정한_팀을_지운다() {
        votes(AwardType.WORST, 1, a.projectId(), 1, AccountType.STUDENT);
        votes(AwardType.WORST, 1, b.projectId(), 1, AccountType.STUDENT);
        decide(AwardType.WORST, 1, a.projectId());

        period(null, LocalDateTime.now().plusHours(1));

        assertThat(tieDecisionRepository.count()).isZero();
        assertAwardError(() -> decide(AwardType.WORST, 1, a.projectId()), HttpStatus.CONFLICT, "VOTING_NOT_ENDED");
    }

    @Test
    void MASTER가_아니면_수상팀을_정하거나_취소할_수_없다() {
        for (AdminRole role : List.of(AdminRole.GENERAL_TEACHER, AdminRole.MAJOR_TEACHER, AdminRole.VOID)) {
            AuthenticatedUser caller = teacher(2L, role);
            assertAwardError(() -> tieDecisionService.decideWinner(caller,
                            new CreateAwardWinnerRequest(AwardType.WORST, 1, a.projectId())),
                    HttpStatus.FORBIDDEN, "RESULT_FORBIDDEN");
            assertAwardError(() -> tieDecisionService.cancelDecision(caller, AwardType.WORST, 1),
                    HttpStatus.FORBIDDEN, "RESULT_FORBIDDEN");
        }
    }

    @Test
    void 심사_1_2_3등은_인기상에서_빠지고_남은_팀_중_순위가_가장_높은_팀이_받는다() {
        Team d = fixture.team("D팀", 1);
        votes(AwardType.POPULAR, 1, a.projectId(), 5, AccountType.STUDENT);
        votes(AwardType.POPULAR, 1, b.projectId(), 4, AccountType.STUDENT);
        votes(AwardType.POPULAR, 1, c.projectId(), 3, AccountType.STUDENT);
        votes(AwardType.POPULAR, 1, d.projectId(), 2, AccountType.STUDENT);
        teacherVote(1L, 1, 1, b.projectId());
        teacherVote(1L, 1, 2, a.projectId());
        teacherVote(1L, 1, 3, c.projectId());

        GetAwardResultResponse result = service.getResult(admin, AwardType.POPULAR, 1);

        assertThat(result.winnerProjectIds()).containsExactly(d.projectId());
        assertThat(result.decidedByJudging()).isFalse();
        assertThat(result.totalVotes()).isEqualTo(14);
        assertThat(result.entries())
                .extracting(GetAwardResultEntryResponse::rank, GetAwardResultEntryResponse::projectId,
                        GetAwardResultEntryResponse::voteCount, GetAwardResultEntryResponse::isExcludedByJudging,
                        GetAwardResultEntryResponse::isWinner)
                .containsExactly(
                        tuple(1, a.projectId(), 5, true, false),
                        tuple(2, b.projectId(), 4, true, false),
                        tuple(3, c.projectId(), 3, true, false),
                        tuple(4, d.projectId(), 2, false, true));
    }

    @Test
    void 남은_팀이_득표가_없으면_인기상_수상팀이_없다() {
        votes(AwardType.POPULAR, 1, a.projectId(), 2, AccountType.STUDENT);
        teacherVote(1L, 1, 1, a.projectId());

        GetAwardResultResponse result = service.getResult(admin, AwardType.POPULAR, 1);

        assertThat(result.winnerProjectIds()).isEmpty();
        assertThat(result.tiedProjectIds()).isEmpty();
        assertThat(result.decidedByJudging()).isFalse();
    }

    @Test
    void 심사_수상팀을_뺀_뒤_남은_팀끼리_동점이면_공동_수상이고_한_팀을_정할_수_있다() {
        votes(AwardType.POPULAR, 1, a.projectId(), 3, AccountType.STUDENT);
        votes(AwardType.POPULAR, 1, b.projectId(), 2, AccountType.STUDENT);
        votes(AwardType.POPULAR, 1, c.projectId(), 2, AccountType.STUDENT);
        teacherVote(1L, 1, 1, a.projectId());
        publish(true);

        assertThat(service.getPublishedWinners(AwardType.POPULAR))
                .extracting(GetAwardWinnerResponse::projectId, GetAwardWinnerResponse::isTied)
                .containsExactly(tuple(b.projectId(), true), tuple(c.projectId(), true));
        assertAwardError(() -> decide(AwardType.POPULAR, 1, a.projectId()), HttpStatus.BAD_REQUEST, "PROJECT_NOT_TIED");
        assertThat(decide(AwardType.POPULAR, 1, c.projectId()).winnerProjectIds()).containsExactly(c.projectId());
    }

    @Test
    void 최다_득표_동점_중_한_팀이_심사_수상팀이면_남은_팀의_단독_수상이다() {
        votes(AwardType.POPULAR, 1, a.projectId(), 2, AccountType.STUDENT);
        votes(AwardType.POPULAR, 1, b.projectId(), 2, AccountType.STUDENT);
        teacherVote(1L, 1, 1, a.projectId());

        GetAwardResultResponse result = service.getResult(admin, AwardType.POPULAR, 1);

        assertThat(result.winnerProjectIds()).containsExactly(b.projectId());
        assertThat(result.decidedByJudging()).isFalse();
    }

    @Test
    void 워스트상은_심사_수상팀도_받는다() {
        votes(AwardType.WORST, 1, a.projectId(), 2, AccountType.STUDENT);
        teacherVote(1L, 1, 1, a.projectId());

        GetAwardResultResponse result = service.getResult(admin, AwardType.WORST, 1);

        assertThat(result.winnerProjectIds()).containsExactly(a.projectId());
        assertThat(result.entries()).noneMatch(GetAwardResultEntryResponse::isExcludedByJudging);
    }

    @Test
    void 이미_확정한_인기상은_그대로이고_공개를_껐다_켜면_심사_수상팀을_빼고_다시_확정한다() {
        votes(AwardType.POPULAR, 1, a.projectId(), 2, AccountType.STUDENT);
        votes(AwardType.POPULAR, 1, b.projectId(), 1, AccountType.STUDENT);
        publish(true);
        teacherVote(1L, 1, 2, a.projectId());
        assertThat(publishedProjectIds()).containsExactly(a.projectId());

        publish(false);
        publish(true);

        assertThat(publishedProjectIds()).containsExactly(b.projectId());
    }

    @Test
    void 공지_뒤_표가_바뀌어_심사_수상팀과_순위가_같아져도_남은_팀은_동점이_아니다() {
        votes(AwardType.POPULAR, 1, a.projectId(), 2, AccountType.STUDENT);
        votes(AwardType.POPULAR, 1, b.projectId(), 2, AccountType.STUDENT);
        noticeRepository.save(new ScoreNotice(true, Instant.now(),
                "[{\"projectId\":" + a.projectId() + ",\"grade\":1,\"rank\":1,\"totalScore\":5}]", 1L));

        GetAwardResultResponse result = service.getResult(admin, AwardType.POPULAR, 1);

        assertThat(result.winnerProjectIds()).containsExactly(b.projectId());
        assertThat(result.tiedProjectIds()).isEmpty();
        assertThat(result.entries())
                .extracting(GetAwardResultEntryResponse::rank, GetAwardResultEntryResponse::projectId,
                        GetAwardResultEntryResponse::isTied, GetAwardResultEntryResponse::isExcludedByJudging)
                .containsExactly(tuple(1, a.projectId(), false, true), tuple(1, b.projectId(), false, false),
                        tuple(3, c.projectId(), false, false));
    }

    private void judgeOtherTeamsAsTop3() {
        List<Team> top3 = List.of(fixture.team("심사1등", 1), fixture.team("심사2등", 1), fixture.team("심사3등", 1));
        for (long evaluatorId = 101; evaluatorId <= 120; evaluatorId++) {
            for (int i = 0; i < top3.size(); i++) {
                teacherVote(evaluatorId, 1, i + 1, top3.get(i).projectId());
            }
        }
    }

    private GetAwardResultResponse decide(AwardType type, int grade, Long projectId) {
        return tieDecisionService.decideWinner(admin, new CreateAwardWinnerRequest(type, grade, projectId));
    }

    private List<Long> publishedProjectIds() {
        return service.getPublishedWinners(AwardType.POPULAR).stream().map(GetAwardWinnerResponse::projectId).toList();
    }

    private void period(LocalDateTime startAt, LocalDateTime endAt) {
        settingService.patchSettings(admin, new PatchAwardSettingRequest(null, null, null, null,
                startAt, endAt, null, null, null));
    }

    private void endVotingWithoutPatch(LocalDateTime endAt) {
        AwardSettingJpaEntity setting = settingRepository.findAll().get(0);
        setting.update(null, null, null, null, null, endAt, null, null, null, admin.userId(), LocalDateTime.now());
        settingRepository.save(setting);
    }

    private void publish(boolean popularPublished) {
        settingService.patchSettings(admin, new PatchAwardSettingRequest(null, null, null, null,
                null, null, popularPublished, null, null));
    }

    private void votes(AwardType type, int grade, Long projectId, int count, AccountType accountType) {
        LocalDateTime now = LocalDateTime.now();
        for (int i = 0; i < count; i++) {
            voteRepository.save(AwardVoteJpaEntity.of(voterSeq.incrementAndGet(), accountType, type, grade, projectId, now));
        }
    }

    private void teacherVote(Long evaluatorId, int grade, int voteRank, Long projectId) {
        teacherVoteRepository.save(TeacherRankVoteJpaEntity.of(evaluatorId, grade, voteRank, projectId, LocalDateTime.now()));
    }
}
