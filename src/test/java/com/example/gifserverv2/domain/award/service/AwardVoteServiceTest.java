package com.example.gifserverv2.domain.award.service;

import com.example.gifserverv2.domain.score.service.EvaluationPeriodService;
import com.example.gifserverv2.domain.score.service.ScoreSupport;
import com.example.gifserverv2.domain.score.service.JudgingWinnerService;
import com.example.gifserverv2.domain.score.service.ScoreNoticeSnapshotReader;
import com.example.gifserverv2.domain.score.service.TeacherRankVoteService;

import com.example.gifserverv2.domain.award.dto.request.CreateAwardVoteRequest;
import com.example.gifserverv2.domain.award.dto.response.GetAwardCandidateResponse;
import com.example.gifserverv2.domain.award.dto.response.GetAwardVoteResponse;
import com.example.gifserverv2.domain.award.entity.AwardSettingJpaEntity;
import com.example.gifserverv2.domain.award.entity.AwardType;
import com.example.gifserverv2.domain.award.entity.AwardVoteJpaEntity;
import com.example.gifserverv2.domain.award.exception.AwardException;
import com.example.gifserverv2.domain.award.repository.AwardSettingJpaRepository;
import com.example.gifserverv2.domain.award.repository.AwardVoteJpaRepository;
import com.example.gifserverv2.domain.award.service.AwardTestFixture.Team;
import com.example.gifserverv2.domain.project.repository.ProjectMemberRepository;
import com.example.gifserverv2.domain.project.repository.ProjectRepository;
import com.example.gifserverv2.domain.user.entity.AccountType;
import com.example.gifserverv2.domain.user.entity.AdminRole;
import com.example.gifserverv2.domain.user.entity.ExternalProfileJpaEntity;
import com.example.gifserverv2.domain.user.repository.ExternalProfileJpaRepository;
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
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static com.example.gifserverv2.domain.award.service.AwardTestFixture.assertAwardError;
import static com.example.gifserverv2.domain.award.service.AwardTestFixture.external;
import static com.example.gifserverv2.domain.award.service.AwardTestFixture.student;
import static com.example.gifserverv2.domain.award.service.AwardTestFixture.teacher;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

/**
 * 테스트 트랜잭션을 끄고 실제로 커밋한다. 서비스의 @Transactional 누락(덮어쓰기가 저장되지 않음)을 잡기 위해서다.
 */
@DataJpaTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect"
})
@Import({JudgingWinnerService.class, ScoreNoticeSnapshotReader.class, JacksonAutoConfiguration.class,
        AwardVoteService.class, AwardSettingService.class, AwardResultService.class, AwardTieDecisionService.class, TeacherRankVoteService.class,
        EvaluationPeriodService.class, ScoreSupport.class, ExternalProfileGuard.class, MutableClock.Config.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class AwardVoteServiceTest {

    @Autowired AwardVoteService service;
    @Autowired AwardVoteJpaRepository voteRepository;
    @Autowired AwardSettingJpaRepository settingRepository;
    @Autowired ProjectRepository projectRepository;
    @Autowired ProjectMemberRepository memberRepository;
    @Autowired UserRepository userRepository;
    @Autowired ExternalProfileJpaRepository externalProfileRepository;
    @Autowired MutableClock clock;

    private AwardTestFixture fixture;
    private Team a1;
    private Team b1;
    private Team a2;
    private Team b2;

    @BeforeEach
    void setUp() {
        fixture = new AwardTestFixture(projectRepository, memberRepository, userRepository, settingRepository);
        a1 = fixture.team("A팀", 1, "한 줄 소개");
        b1 = fixture.team("B팀", 1);
        a2 = fixture.team("2A팀", 2);
        b2 = fixture.team("2B팀", 2);
    }

    @AfterEach
    void tearDown() {
        clock.reset();
        voteRepository.deleteAll();
        settingRepository.deleteAll();
        externalProfileRepository.deleteAll();
        memberRepository.deleteAll();
        projectRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    void 같은_상_학년에_다시_투표하면_행을_덮어쓰고_상_학년마다_한_표씩_최대_네_표다() {
        fixture.openVoting(true, false, false, true);
        Team c1 = fixture.team("C팀", 1);
        AuthenticatedUser voter = student(a1.memberUserId());

        service.saveMyVote(voter, vote(AwardType.POPULAR, 2, a2.projectId()));
        service.saveMyVote(voter, vote(AwardType.POPULAR, 2, b2.projectId()));
        service.saveMyVote(voter, vote(AwardType.POPULAR, 1, b1.projectId()));
        service.saveMyVote(voter, vote(AwardType.WORST, 1, c1.projectId()));
        GetAwardVoteResponse response = service.saveMyVote(voter, vote(AwardType.WORST, 2, a2.projectId()));

        assertThat(voteRepository.findByUserId(voter.userId()))
                .extracting(AwardVoteJpaEntity::getType, AwardVoteJpaEntity::getGrade, AwardVoteJpaEntity::getProjectId,
                        AwardVoteJpaEntity::getAccountType)
                .containsExactlyInAnyOrder(
                        tuple(AwardType.POPULAR, 2, b2.projectId(), AccountType.STUDENT),
                        tuple(AwardType.POPULAR, 1, b1.projectId(), AccountType.STUDENT),
                        tuple(AwardType.WORST, 1, c1.projectId(), AccountType.STUDENT),
                        tuple(AwardType.WORST, 2, a2.projectId(), AccountType.STUDENT));
        assertThat(response.votes()).containsExactly(
                Map.entry(AwardType.POPULAR, Map.of(1, b1.projectId(), 2, b2.projectId())),
                Map.entry(AwardType.WORST, Map.of(1, c1.projectId(), 2, a2.projectId())));
    }

    @Test
    void 일학년_학생도_이학년_팀에_투표할_수_있다() {
        fixture.openVoting(true, false, false, false);

        service.saveMyVote(student(a1.memberUserId()), vote(AwardType.POPULAR, 2, a2.projectId()));

        assertThat(voteRepository.findByUserIdAndTypeAndGrade(a1.memberUserId(), AwardType.POPULAR, 2)).isPresent();
    }

    @Test
    void 학생은_자기_팀에_투표할_수_없고_다른_팀은_된다() {
        fixture.openVoting(true, false, false, false);
        AuthenticatedUser voter = student(a1.memberUserId());

        assertAwardError(() -> service.saveMyVote(voter, vote(AwardType.POPULAR, 1, a1.projectId())),
                HttpStatus.BAD_REQUEST, "OWN_TEAM_VOTE");
        service.saveMyVote(voter, vote(AwardType.POPULAR, 1, b1.projectId()));

        assertThat(voteRepository.findByUserId(voter.userId())).singleElement()
                .extracting(AwardVoteJpaEntity::getProjectId).isEqualTo(b1.projectId());
    }

    @Test
    void 인기상과_워스트상에_같은_팀을_고르면_400이고_기존_표는_그대로다() {
        fixture.openVoting(true, false, false, true);
        AuthenticatedUser voter = student(a1.memberUserId());
        service.saveMyVote(voter, vote(AwardType.POPULAR, 2, a2.projectId()));

        assertAwardError(() -> service.saveMyVote(voter, vote(AwardType.WORST, 2, a2.projectId())),
                HttpStatus.BAD_REQUEST, "SAME_TEAM_VOTE");
        service.saveMyVote(voter, vote(AwardType.WORST, 2, b2.projectId()));
        assertAwardError(() -> service.saveMyVote(voter, vote(AwardType.POPULAR, 2, b2.projectId())),
                HttpStatus.BAD_REQUEST, "SAME_TEAM_VOTE");
        service.saveMyVote(voter, vote(AwardType.POPULAR, 2, a2.projectId()));

        assertThat(voteRepository.findByUserId(voter.userId()))
                .extracting(AwardVoteJpaEntity::getType, AwardVoteJpaEntity::getProjectId)
                .containsExactlyInAnyOrder(
                        tuple(AwardType.POPULAR, a2.projectId()),
                        tuple(AwardType.WORST, b2.projectId()));
    }

    @Test
    void 다른_사용자가_다른_상에_고른_팀에는_투표할_수_있다() {
        fixture.openVoting(true, false, false, true);
        service.saveMyVote(student(a1.memberUserId()), vote(AwardType.POPULAR, 2, a2.projectId()));

        service.saveMyVote(student(b1.memberUserId()), vote(AwardType.WORST, 2, a2.projectId()));

        assertThat(voteRepository.count()).isEqualTo(2);
    }

    @Test
    void 워스트상이_꺼지면_전에_워스트상에_고른_팀을_인기상에_고를_수_있다() {
        fixture.openVoting(true, false, false, true);
        AuthenticatedUser voter = student(a1.memberUserId());
        service.saveMyVote(voter, vote(AwardType.WORST, 2, a2.projectId()));

        fixture.openVoting(true, false, false, false);
        service.saveMyVote(voter, vote(AwardType.POPULAR, 2, a2.projectId()));

        assertThat(voteRepository.count()).isEqualTo(2);
    }

    @Test
    void 두_상에_같은_팀을_동시에_투표해도_한쪽만_저장된다() throws Exception {
        fixture.openVoting(true, false, false, true);
        AuthenticatedUser voter = student(a1.memberUserId());
        CyclicBarrier barrier = new CyclicBarrier(2);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            for (int round = 0; round < 10; round++) {
                List<Future<Boolean>> results = Arrays.stream(AwardType.values())
                        .map(type -> pool.submit(() -> {
                            barrier.await(10, TimeUnit.SECONDS);
                            try {
                                service.saveMyVote(voter, vote(type, 2, a2.projectId()));
                                return true;
                            } catch (AwardException e) {
                                assertThat(e.getCode()).isEqualTo("SAME_TEAM_VOTE");
                                return false;
                            }
                        }))
                        .toList();
                assertThat(List.of(results.get(0).get(20, TimeUnit.SECONDS), results.get(1).get(20, TimeUnit.SECONDS)))
                        .containsExactlyInAnyOrder(true, false);
                assertThat(voteRepository.count()).isEqualTo(1);
                voteRepository.deleteAll();
            }
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void 꺼진_투표자_유형은_403이고_켜진_선생님은_투표된다() {
        fixture.openVoting(false, true, false, false);

        assertAwardError(() -> service.saveMyVote(student(a1.memberUserId()), vote(AwardType.POPULAR, 1, b1.projectId())),
                HttpStatus.FORBIDDEN, "VOTER_TYPE_DISABLED");
        service.saveMyVote(teacher(900L, AdminRole.GENERAL_TEACHER), vote(AwardType.POPULAR, 1, a1.projectId()));

        assertThat(voteRepository.findByUserId(900L)).singleElement()
                .extracting(AwardVoteJpaEntity::getAccountType).isEqualTo(AccountType.TEACHER);
    }

    @Test
    void 개발팀과_세부_역할_없는_관리자는_투표할_수_없다() {
        fixture.openVoting(true, true, true, true);

        assertAwardError(() -> service.saveMyVote(teacher(901L, AdminRole.VOID), vote(AwardType.POPULAR, 1, a1.projectId())),
                HttpStatus.FORBIDDEN, "VOTER_NOT_ALLOWED");
        assertAwardError(() -> service.saveMyVote(teacher(902L, null), vote(AwardType.POPULAR, 1, a1.projectId())),
                HttpStatus.FORBIDDEN, "VOTER_NOT_ALLOWED");
        assertThat(voteRepository.count()).isZero();
    }

    @Test
    void 외부_사용자는_프로필을_입력해야_투표할_수_있다() {
        fixture.openVoting(false, false, true, false);
        Long externalId = fixture.externalUser();

        assertAwardError(() -> service.saveMyVote(external(externalId), vote(AwardType.POPULAR, 1, a1.projectId())),
                HttpStatus.FORBIDDEN, "PROFILE_REQUIRED");

        externalProfileRepository.save(ExternalProfileJpaEntity.create(externalId, "외부인", "enc", "hash", Instant.now()));
        service.saveMyVote(external(externalId), vote(AwardType.POPULAR, 1, a1.projectId()));

        assertThat(voteRepository.findByUserId(externalId)).singleElement()
                .extracting(AwardVoteJpaEntity::getAccountType).isEqualTo(AccountType.EXTERNAL);
    }

    @Test
    void 외부_사용자_유형이_꺼져_있으면_프로필보다_먼저_403이다() {
        fixture.openVoting(true, true, false, false);
        Long externalId = fixture.externalUser();

        assertAwardError(() -> service.saveMyVote(external(externalId), vote(AwardType.POPULAR, 1, a1.projectId())),
                HttpStatus.FORBIDDEN, "VOTER_TYPE_DISABLED");
    }

    @Test
    void 워스트상이_꺼져_있으면_워스트_투표는_400이고_인기상은_된다() {
        fixture.openVoting(true, false, false, false);
        AuthenticatedUser voter = student(a1.memberUserId());

        assertAwardError(() -> service.saveMyVote(voter, vote(AwardType.WORST, 1, b1.projectId())),
                HttpStatus.BAD_REQUEST, "AWARD_TYPE_DISABLED");
        service.saveMyVote(voter, vote(AwardType.POPULAR, 1, b1.projectId()));

        assertThat(voteRepository.findByUserId(voter.userId())).extracting(AwardVoteJpaEntity::getType)
                .containsExactly(AwardType.POPULAR);
    }

    @Test
    void 설정이_없으면_403이고_기간_밖이면_400이다() {
        AuthenticatedUser voter = student(a1.memberUserId());
        assertAwardError(() -> service.saveMyVote(voter, vote(AwardType.POPULAR, 1, b1.projectId())),
                HttpStatus.FORBIDDEN, "VOTER_TYPE_DISABLED");

        LocalDateTime now = LocalDateTime.now();
        fixture.saveSetting(true, false, false, false, now.plusHours(1), now.plusHours(2), false, false, false);
        assertAwardError(() -> service.saveMyVote(voter, vote(AwardType.POPULAR, 1, b1.projectId())),
                HttpStatus.BAD_REQUEST, "OUT_OF_VOTING_PERIOD");

        fixture.saveSetting(true, false, false, false, now.minusHours(2), now.minusHours(1), false, false, false);
        assertAwardError(() -> service.saveMyVote(voter, vote(AwardType.POPULAR, 1, b1.projectId())),
                HttpStatus.BAD_REQUEST, "OUT_OF_VOTING_PERIOD");
        assertThat(voteRepository.count()).isZero();
    }

    @Test
    void 기간을_정하지_않았으면_기본_기간_밖에서는_400이다() {
        clock.set(LocalDateTime.of(2026, 12, 24, 12, 0));
        fixture.saveSetting(true, false, false, false, null, null, false, false, false, LocalDateTime.of(2026, 12, 24, 12, 0));

        assertAwardError(() -> service.saveMyVote(student(a1.memberUserId()), vote(AwardType.POPULAR, 1, b1.projectId())),
                HttpStatus.BAD_REQUEST, "OUT_OF_VOTING_PERIOD");
    }

    @Test
    void 기간을_정하지_않았으면_기본_기간_안에서는_투표할_수_있다() {
        clock.set(LocalDateTime.of(2026, 12, 28, 12, 0));
        fixture.saveSetting(true, false, false, false, null, null, false, false, false, LocalDateTime.of(2026, 12, 28, 12, 0));

        GetAwardVoteResponse response = service.saveMyVote(student(a1.memberUserId()), vote(AwardType.POPULAR, 1, b1.projectId()));

        assertThat(response.votes().get(AwardType.POPULAR)).containsExactly(Map.entry(1, b1.projectId()));
        assertThat(response.isOpen()).isTrue();
        assertThat(response.startAt()).isEqualTo(LocalDateTime.of(2026, 12, 28, 10, 0));
        assertThat(response.endAt()).isEqualTo(LocalDateTime.of(2026, 12, 29, 23, 59, 59));
    }

    @Test
    void 검사_순서는_유형_기간_상_프로젝트_순이다() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 24, 12, 0);
        clock.set(now);
        AuthenticatedUser voter = student(a1.memberUserId());

        fixture.saveSetting(false, false, false, false, now.minusHours(2), now.minusHours(1), false, false, false);
        assertAwardError(() -> service.saveMyVote(voter, vote(AwardType.WORST, 2, b1.projectId())),
                HttpStatus.FORBIDDEN, "VOTER_TYPE_DISABLED");

        fixture.saveSetting(true, false, false, false, null, null, false, false, false, now);
        assertAwardError(() -> service.saveMyVote(voter, vote(AwardType.WORST, 2, b1.projectId())),
                HttpStatus.BAD_REQUEST, "OUT_OF_VOTING_PERIOD");

        fixture.saveSetting(true, false, false, false, now.minusHours(1), now.plusHours(1), false, false, false);
        assertAwardError(() -> service.saveMyVote(voter, vote(AwardType.WORST, 2, a1.projectId())),
                HttpStatus.BAD_REQUEST, "AWARD_TYPE_DISABLED");
        assertAwardError(() -> service.saveMyVote(voter, vote(AwardType.POPULAR, 2, a1.projectId())),
                HttpStatus.BAD_REQUEST, "PROJECT_NOT_IN_GRADE");
    }

    @Test
    void 없는_프로젝트는_404_다른_학년_팀은_400이다() {
        fixture.openVoting(true, false, false, false);
        AuthenticatedUser voter = student(a1.memberUserId());

        assertAwardError(() -> service.saveMyVote(voter, vote(AwardType.POPULAR, 1, 999_999L)),
                HttpStatus.NOT_FOUND, "PROJECT_NOT_FOUND");
        assertAwardError(() -> service.saveMyVote(voter, vote(AwardType.POPULAR, 1, a2.projectId())),
                HttpStatus.BAD_REQUEST, "PROJECT_NOT_IN_GRADE");
    }

    @Test
    void 잘못된_학년은_400이다() {
        assertAwardError(() -> service.saveMyVote(student(a1.memberUserId()), vote(AwardType.POPULAR, 3, a1.projectId())),
                HttpStatus.BAD_REQUEST, "INVALID_GRADE");
        assertAwardError(() -> service.getCandidates(student(a1.memberUserId()), 3),
                HttpStatus.BAD_REQUEST, "INVALID_GRADE");
        assertAwardError(() -> service.getCandidates(student(a1.memberUserId()), null),
                HttpStatus.BAD_REQUEST, "INVALID_GRADE");
    }

    @Test
    void 후보는_프로젝트_ID_순이고_내_팀과_저장된_요약을_담는다() {
        List<GetAwardCandidateResponse> candidates = service.getCandidates(student(a1.memberUserId()), 1);

        assertThat(candidates)
                .extracting(GetAwardCandidateResponse::projectId, GetAwardCandidateResponse::teamName,
                        GetAwardCandidateResponse::logo, GetAwardCandidateResponse::summary,
                        GetAwardCandidateResponse::grade, GetAwardCandidateResponse::isMyTeam)
                .containsExactly(
                        tuple(a1.projectId(), "A팀", "A팀.png", "한 줄 소개", 1, true),
                        tuple(b1.projectId(), "B팀", "B팀.png", null, 1, false));
        assertThat(service.getCandidates(teacher(900L, AdminRole.VOID), 2))
                .extracting(GetAwardCandidateResponse::projectId, GetAwardCandidateResponse::isMyTeam)
                .containsExactly(tuple(a2.projectId(), false), tuple(b2.projectId(), false));
    }

    @Test
    void 내_투표_현황은_모든_상을_키로_담고_켜진_상이_설정을_따른다() {
        GetAwardVoteResponse none = service.getMyVote(student(a1.memberUserId()));
        assertThat(none.votes()).containsOnlyKeys(AwardType.POPULAR, AwardType.WORST);
        assertThat(none.votes().values()).allSatisfy(byGrade -> assertThat(byGrade).isEmpty());
        assertThat(none.enabledTypes()).containsExactly(AwardType.POPULAR);
        assertThat(none.isOpen()).isEqualTo(isWithinDefaultPeriod(LocalDateTime.now()));
        assertThat(none.voterEnabled()).isFalse();
        assertThat(none.startAt()).isEqualTo(AwardSettingJpaEntity.defaultStartAt(LocalDateTime.now().getYear()));
        assertThat(none.accountType()).isEqualTo(AccountType.STUDENT);

        fixture.openVoting(true, true, false, true);
        service.saveMyVote(student(a1.memberUserId()), vote(AwardType.POPULAR, 1, b1.projectId()));

        GetAwardVoteResponse opened = service.getMyVote(student(a1.memberUserId()));
        assertThat(opened.votes().get(AwardType.POPULAR)).containsExactly(Map.entry(1, b1.projectId()));
        assertThat(opened.votes().get(AwardType.WORST)).isEmpty();
        assertThat(opened.enabledTypes()).containsExactly(AwardType.POPULAR, AwardType.WORST);
        assertThat(opened.isOpen()).isTrue();
        assertThat(opened.voterEnabled()).isTrue();

        GetAwardVoteResponse devTeam = service.getMyVote(teacher(901L, AdminRole.VOID));
        assertThat(devTeam.accountType()).isEqualTo(AccountType.TEACHER);
        assertThat(devTeam.voterEnabled()).isFalse();
    }

    @Test
    void 설정이_꺼져도_저장된_표는_현황에_그대로_보인다() {
        fixture.openVoting(true, false, false, true);
        service.saveMyVote(student(a1.memberUserId()), vote(AwardType.WORST, 1, b1.projectId()));

        fixture.saveSetting(false, false, false, false, null, null, false, false, false);
        GetAwardVoteResponse response = service.getMyVote(student(a1.memberUserId()));

        assertThat(response.votes().get(AwardType.WORST)).containsExactly(Map.entry(1, b1.projectId()));
        assertThat(response.enabledTypes()).containsExactly(AwardType.POPULAR);
        assertThat(response.voterEnabled()).isFalse();
    }

    private static CreateAwardVoteRequest vote(AwardType type, int grade, Long projectId) {
        return new CreateAwardVoteRequest(type, grade, projectId);
    }

    private static boolean isWithinDefaultPeriod(LocalDateTime now) {
        return !now.isBefore(AwardSettingJpaEntity.defaultStartAt(now.getYear()))
                && !now.isAfter(AwardSettingJpaEntity.defaultEndAt(now.getYear()));
    }
}
