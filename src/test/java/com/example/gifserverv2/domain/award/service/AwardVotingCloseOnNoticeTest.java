package com.example.gifserverv2.domain.award.service;

import com.example.gifserverv2.domain.award.dto.request.CreateAwardVoteRequest;
import com.example.gifserverv2.domain.award.dto.request.CreateAwardWinnerRequest;
import com.example.gifserverv2.domain.award.dto.request.PatchAwardSettingRequest;
import com.example.gifserverv2.domain.award.dto.response.GetAwardVoteResponse;
import com.example.gifserverv2.domain.award.dto.response.GetAwardWinnerResponse;
import com.example.gifserverv2.domain.award.entity.AwardSettingJpaEntity;
import com.example.gifserverv2.domain.award.entity.AwardType;
import com.example.gifserverv2.domain.award.entity.AwardVoteJpaEntity;
import com.example.gifserverv2.domain.award.repository.AwardSettingJpaRepository;
import com.example.gifserverv2.domain.award.repository.AwardTieDecisionJpaRepository;
import com.example.gifserverv2.domain.award.repository.AwardVoteJpaRepository;
import com.example.gifserverv2.domain.award.repository.AwardWinnerSnapshotJpaRepository;
import com.example.gifserverv2.domain.award.service.AwardTestFixture.Team;
import com.example.gifserverv2.domain.project.repository.ProjectMemberRepository;
import com.example.gifserverv2.domain.project.repository.ProjectRepository;
import com.example.gifserverv2.domain.score.entity.ScoreNotice;
import com.example.gifserverv2.domain.score.repository.ScoreNoticeRepository;
import com.example.gifserverv2.domain.score.service.EvaluationPeriodService;
import com.example.gifserverv2.domain.score.service.JudgingWinnerService;
import com.example.gifserverv2.domain.score.service.ScoreNoticeSnapshotReader;
import com.example.gifserverv2.domain.score.service.ScoreSupport;
import com.example.gifserverv2.domain.score.service.TeacherRankVoteService;
import com.example.gifserverv2.domain.user.entity.AccountType;
import com.example.gifserverv2.domain.user.entity.AdminRole;
import com.example.gifserverv2.domain.user.repository.UserRepository;
import com.example.gifserverv2.domain.user.service.ExternalProfileGuard;
import com.example.gifserverv2.global.security.AuthenticatedUser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

import static com.example.gifserverv2.domain.award.service.AwardTestFixture.assertAwardError;
import static com.example.gifserverv2.domain.award.service.AwardTestFixture.student;
import static com.example.gifserverv2.domain.award.service.AwardTestFixture.teacher;
import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect"
})
@Import({JudgingWinnerService.class, ScoreNoticeSnapshotReader.class, JacksonAutoConfiguration.class,
        AwardVoteService.class, AwardSettingService.class, AwardResultService.class, AwardTieDecisionService.class,
        TeacherRankVoteService.class, EvaluationPeriodService.class, ScoreSupport.class, ExternalProfileGuard.class,
        MutableClock.Config.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class AwardVotingCloseOnNoticeTest {

    private static final LocalDateTime START = LocalDateTime.of(2026, 12, 28, 10, 0);
    private static final LocalDateTime END = LocalDateTime.of(2027, 1, 5, 18, 0);
    private static final LocalDateTime NOTICED = LocalDateTime.of(2026, 12, 31, 12, 0);

    @Autowired AwardVoteService voteService;
    @Autowired AwardSettingService settingService;
    @Autowired AwardResultService resultService;
    @Autowired AwardTieDecisionService tieDecisionService;
    @Autowired AwardVoteJpaRepository voteRepository;
    @Autowired AwardSettingJpaRepository settingRepository;
    @Autowired AwardWinnerSnapshotJpaRepository snapshotRepository;
    @Autowired AwardTieDecisionJpaRepository tieDecisionRepository;
    @Autowired ScoreNoticeRepository noticeRepository;
    @Autowired ProjectRepository projectRepository;
    @Autowired ProjectMemberRepository memberRepository;
    @Autowired UserRepository userRepository;
    @Autowired MutableClock clock;

    private final AuthenticatedUser master = teacher(1L, AdminRole.MASTER);

    private AwardTestFixture fixture;
    private Team a;
    private Team b;
    private AuthenticatedUser voter;

    @BeforeEach
    void setUp() {
        fixture = new AwardTestFixture(projectRepository, memberRepository, userRepository, settingRepository);
        a = fixture.team("A팀", 1);
        b = fixture.team("B팀", 1);
        voter = student(fixture.team("투표자팀", 2).memberUserId());
        clock.set(NOTICED);
    }

    @AfterEach
    void tearDown() {
        clock.reset();
        voteRepository.deleteAll();
        settingRepository.deleteAll();
        snapshotRepository.deleteAll();
        tieDecisionRepository.deleteAll();
        noticeRepository.deleteAll();
        memberRepository.deleteAll();
        projectRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    void 성적_공지와_인기상_공개_중_하나만_했으면_투표가_열려_있다() {
        saveSetting(false, true, false);
        assertThat(vote(AwardType.POPULAR, a).isOpen()).isTrue();

        saveSetting(false, false, false);
        publishNotice(NOTICED);
        GetAwardVoteResponse response = vote(AwardType.POPULAR, b);

        assertThat(response.isOpen()).isTrue();
        assertThat(response.enabledTypes()).containsExactly(AwardType.POPULAR);
        assertThat(response.endAt()).isEqualTo(END);
    }

    @Test
    void 결과가_공지되면_기간이_남아도_투표할_수_없고_닫힌_시각을_종료_시각으로_준다() {
        saveSetting(false, true, false);
        vote(AwardType.POPULAR, a);
        publishNotice(NOTICED);

        assertAwardError(() -> vote(AwardType.POPULAR, b), HttpStatus.BAD_REQUEST, "AWARD_TYPE_DISABLED");

        GetAwardVoteResponse response = voteService.getMyVote(voter);
        assertThat(response.isOpen()).isFalse();
        assertThat(response.enabledTypes()).isEmpty();
        assertThat(response.endAt()).isEqualTo(NOTICED);
        assertThat(response.votes().get(AwardType.POPULAR)).containsEntry(1, a.projectId());
        assertThat(settingService.getSettings(master).isOpen()).isFalse();
        assertThat(settingService.getSettings(master).endAt()).isEqualTo(END);
    }

    @Test
    void 워스트상은_인기상이_공지돼도_투표할_수_있고_인기상에_고른_팀도_고를_수_있다() {
        saveSetting(true, true, false);
        vote(AwardType.POPULAR, a);
        assertAwardError(() -> vote(AwardType.WORST, a), HttpStatus.BAD_REQUEST, "SAME_TEAM_VOTE");
        publishNotice(NOTICED);

        assertAwardError(() -> vote(AwardType.POPULAR, b), HttpStatus.BAD_REQUEST, "AWARD_TYPE_DISABLED");
        GetAwardVoteResponse response = vote(AwardType.WORST, a);

        assertThat(response.isOpen()).isTrue();
        assertThat(response.enabledTypes()).containsExactly(AwardType.WORST);
        assertThat(response.endAt()).isEqualTo(END);
    }

    @Test
    void 공지_뒤_유예가_지나면_기간이_남아도_인기상만_확정한다() {
        saveSetting(true, true, true);
        ballot(AwardType.POPULAR, 100L, a);
        ballot(AwardType.WORST, 100L, b);
        publishNotice(NOTICED);

        clock.set(NOTICED.plusSeconds(30));
        settingService.finalizePublishedWinners();
        assertThat(isFinalized(AwardType.POPULAR)).isFalse();

        clock.set(NOTICED.plusSeconds(31));
        settingService.finalizePublishedWinners();
        assertThat(isFinalized(AwardType.POPULAR)).isTrue();
        assertThat(isFinalized(AwardType.WORST)).isFalse();

        ballot(AwardType.POPULAR, 101L, b);
        ballot(AwardType.POPULAR, 102L, b);
        assertThat(publishedPopular()).containsExactly(a.projectId());
    }

    @Test
    void 공지로_닫힌_동안_설정을_저장해도_확정한_수상팀과_동점_결정이_남고_종료_시각을_미뤄도_다시_열리지_않는다() {
        saveSetting(false, true, false);
        ballot(AwardType.POPULAR, 100L, a);
        ballot(AwardType.POPULAR, 101L, b);
        publishNotice(NOTICED);
        CreateAwardWinnerRequest decision = new CreateAwardWinnerRequest(AwardType.POPULAR, 1, b.projectId());
        assertAwardError(() -> tieDecisionService.decideWinner(master, decision), HttpStatus.CONFLICT, "VOTING_NOT_ENDED");

        clock.set(NOTICED.plusMinutes(1));
        settingService.finalizePublishedWinners();
        tieDecisionService.decideWinner(master, decision);
        settingService.patchSettings(master, new PatchAwardSettingRequest(null, null, null, null,
                null, END.plusDays(1), null, null, true));

        assertThat(isFinalized(AwardType.POPULAR)).isTrue();
        assertThat(publishedPopular()).containsExactly(b.projectId());
        assertAwardError(() -> vote(AwardType.POPULAR, a), HttpStatus.BAD_REQUEST, "AWARD_TYPE_DISABLED");
    }

    @Test
    void 인기상을_비공개로_바꾸면_확정과_동점_결정을_지우고_기간_안이면_다시_투표할_수_있다() {
        saveSetting(false, true, false);
        ballot(AwardType.POPULAR, 100L, a);
        ballot(AwardType.POPULAR, 101L, b);
        publishNotice(NOTICED);
        clock.set(NOTICED.plusMinutes(1));
        settingService.finalizePublishedWinners();
        tieDecisionService.decideWinner(master, new CreateAwardWinnerRequest(AwardType.POPULAR, 1, b.projectId()));

        assertThat(settingService.patchSettings(master, publishPopular(false)).isOpen()).isTrue();
        assertThat(isFinalized(AwardType.POPULAR)).isFalse();
        assertThat(tieDecisionRepository.count()).isZero();
        assertThat(vote(AwardType.POPULAR, a).isOpen()).isTrue();

        assertThat(settingService.patchSettings(master, publishPopular(true)).isOpen()).isFalse();
    }

    @Test
    void 성적_공지_뒤에_인기상을_공개하면_공개한_시각부터_닫힌다() {
        saveSetting(false, false, false);
        publishNotice(NOTICED.minusDays(1));
        vote(AwardType.POPULAR, a);

        assertThat(settingService.patchSettings(master, publishPopular(true)).isOpen()).isFalse();
        assertThat(isFinalized(AwardType.POPULAR)).isFalse();
        assertThat(voteService.getMyVote(voter).endAt()).isEqualTo(NOTICED);

        clock.set(NOTICED.plusSeconds(31));
        settingService.finalizePublishedWinners();
        assertThat(isFinalized(AwardType.POPULAR)).isTrue();
    }

    @Test
    void 공지로_닫힌_뒤_다른_설정을_저장하거나_공지를_다시_발행해도_닫힌_시각이_그대로다() {
        saveSetting(false, true, false);
        ballot(AwardType.POPULAR, 100L, a);
        ballot(AwardType.POPULAR, 101L, b);
        publishNotice(NOTICED);

        LocalDateTime later = NOTICED.plusHours(1);
        clock.set(later);
        publishNotice(later);
        settingService.patchSettings(master, new PatchAwardSettingRequest(null, null, null, null,
                null, null, true, null, true));

        assertThat(isFinalized(AwardType.POPULAR)).isTrue();
        assertThat(voteService.getMyVote(voter).endAt()).isEqualTo(NOTICED);
        tieDecisionService.decideWinner(master, new CreateAwardWinnerRequest(AwardType.POPULAR, 1, b.projectId()));
        assertThat(publishedPopular()).containsExactly(b.projectId());
    }

    @Test
    void 공개_시각이_없는_기존_설정은_성적_공지_시각에_닫힌_것으로_본다() {
        saveSetting(false, true, false);
        AwardSettingJpaEntity setting = resultService.loadSettingOrDefault();
        ReflectionTestUtils.setField(setting, "popularPublishedAt", null);
        settingRepository.save(setting);
        publishNotice(NOTICED);

        GetAwardVoteResponse response = voteService.getMyVote(voter);

        assertThat(response.isOpen()).isFalse();
        assertThat(response.endAt()).isEqualTo(NOTICED);
    }

    @Test
    void 지난_공지와_공개_상태가_남아_있으면_새_기간에도_닫혀_있고_비공개로_함께_바꾸면_열린다() {
        saveSetting(false, true, false);
        publishNotice(NOTICED);
        LocalDateTime newStart = START.plusYears(1);
        LocalDateTime newEnd = END.plusYears(1);
        clock.set(newStart.plusHours(1));

        assertThat(settingService.patchSettings(master, new PatchAwardSettingRequest(null, null, null, null,
                newStart, newEnd, null, null, null)).isOpen()).isFalse();
        assertAwardError(() -> vote(AwardType.POPULAR, a), HttpStatus.BAD_REQUEST, "AWARD_TYPE_DISABLED");

        assertThat(settingService.patchSettings(master, new PatchAwardSettingRequest(null, null, null, null,
                newStart, newEnd, false, null, null)).isOpen()).isTrue();
        assertThat(vote(AwardType.POPULAR, a).isOpen()).isTrue();
    }

    @Test
    void 기간이_끝난_뒤_공지하면_종료_시각은_설정한_값_그대로다() {
        saveSetting(false, true, false);
        clock.set(END.plusDays(1));
        publishNotice(END.plusHours(1));

        GetAwardVoteResponse response = voteService.getMyVote(voter);

        assertThat(response.isOpen()).isFalse();
        assertThat(response.endAt()).isEqualTo(END);
        assertAwardError(() -> vote(AwardType.POPULAR, a), HttpStatus.BAD_REQUEST, "OUT_OF_VOTING_PERIOD");
    }

    private void saveSetting(boolean worst, boolean popularPublished, boolean worstPublished) {
        fixture.saveSetting(true, true, true, worst, START, END, popularPublished, worstPublished, false, START);
    }

    private static PatchAwardSettingRequest publishPopular(boolean published) {
        return new PatchAwardSettingRequest(null, null, null, null, null, null, published, null, null);
    }

    private void publishNotice(LocalDateTime publishedAt) {
        noticeRepository.save(new ScoreNotice(true, publishedAt.atZone(clock.getZone()).toInstant(), "[]", 1L));
    }

    private GetAwardVoteResponse vote(AwardType type, Team team) {
        return voteService.saveMyVote(voter, new CreateAwardVoteRequest(type, 1, team.projectId()));
    }

    private void ballot(AwardType type, Long userId, Team team) {
        voteRepository.save(AwardVoteJpaEntity.of(userId, AccountType.STUDENT, type, 1, team.projectId(), START));
    }

    private boolean isFinalized(AwardType type) {
        return resultService.loadSettingOrDefault().isWinnerFinalized(type);
    }

    private List<Long> publishedPopular() {
        return resultService.getPublishedWinners(AwardType.POPULAR).stream().map(GetAwardWinnerResponse::projectId).toList();
    }
}
