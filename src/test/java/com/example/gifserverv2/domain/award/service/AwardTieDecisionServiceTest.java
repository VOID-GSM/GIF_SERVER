package com.example.gifserverv2.domain.award.service;

import com.example.gifserverv2.domain.award.dto.request.CreateAwardWinnerRequest;
import com.example.gifserverv2.domain.award.dto.response.GetAwardResultResponse;
import com.example.gifserverv2.domain.award.entity.AwardSettingJpaEntity;
import com.example.gifserverv2.domain.award.entity.AwardTieDecisionJpaEntity;
import com.example.gifserverv2.domain.award.entity.AwardType;
import com.example.gifserverv2.domain.award.entity.AwardVoteJpaEntity;
import com.example.gifserverv2.domain.award.exception.AwardErrorCode;
import com.example.gifserverv2.domain.award.exception.AwardException;
import com.example.gifserverv2.domain.award.repository.AwardSettingJpaRepository;
import com.example.gifserverv2.domain.award.repository.AwardTieDecisionJpaRepository;
import com.example.gifserverv2.domain.award.repository.AwardVoteJpaRepository;
import com.example.gifserverv2.domain.award.service.AwardTestFixture.Team;
import com.example.gifserverv2.domain.project.repository.ProjectMemberRepository;
import com.example.gifserverv2.domain.project.repository.ProjectRepository;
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
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

import static com.example.gifserverv2.domain.award.service.AwardTestFixture.teacher;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 테스트 트랜잭션을 끄고 실제로 커밋한다. 설정을 저장한 적 없이 기본 기간이 끝난 상태를 시계를 옮겨 만든다.
 */
@DataJpaTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect"
})
@Import({JudgingWinnerService.class, ScoreNoticeSnapshotReader.class, JacksonAutoConfiguration.class,
        AwardTieDecisionService.class, AwardResultService.class, TeacherRankVoteService.class,
        EvaluationPeriodService.class, ScoreSupport.class, MutableClock.Config.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class AwardTieDecisionServiceTest {

    @Autowired AwardTieDecisionService service;
    @Autowired AwardSettingJpaRepository settingRepository;
    @Autowired AwardTieDecisionJpaRepository tieDecisionRepository;
    @Autowired AwardVoteJpaRepository voteRepository;
    @Autowired ProjectRepository projectRepository;
    @Autowired ProjectMemberRepository memberRepository;
    @Autowired UserRepository userRepository;
    @Autowired MutableClock clock;

    private final AuthenticatedUser master = teacher(1L, AdminRole.MASTER);

    @AfterEach
    void tearDown() {
        clock.reset();
        voteRepository.deleteAll();
        tieDecisionRepository.deleteAll();
        settingRepository.deleteAll();
        memberRepository.deleteAll();
        projectRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    void 설정을_저장한_적이_없으면_잠글_기본값_행을_만들고_수상팀을_정한다() {
        AwardTestFixture fixture = new AwardTestFixture(projectRepository, memberRepository, userRepository, settingRepository);
        Team a = fixture.team("A팀", 1);
        Team b = fixture.team("B팀", 1);
        LocalDateTime now = AwardSettingJpaEntity.defaultEndAt(LocalDateTime.now().getYear()).plusDays(1);
        clock.set(now);
        voteRepository.save(AwardVoteJpaEntity.of(100L, AccountType.STUDENT, AwardType.WORST, 1, a.projectId(), now));
        voteRepository.save(AwardVoteJpaEntity.of(101L, AccountType.STUDENT, AwardType.WORST, 1, b.projectId(), now));

        GetAwardResultResponse result = service.decideWinner(master,
                new CreateAwardWinnerRequest(AwardType.WORST, 1, b.projectId()));

        assertThat(result.winnerProjectIds()).containsExactly(b.projectId());
        assertThat(tieDecisionRepository.count()).isEqualTo(1);
        AwardSettingJpaEntity saved = settingRepository.findById(AwardSettingJpaEntity.SINGLETON_ID).orElseThrow();
        assertThat(saved.isPublished(AwardType.WORST)).isFalse();
        assertThat(saved.isVotingEnded(now)).isTrue();
    }

    @Test
    void 설정을_저장한_적이_없어도_잠글_기본값_행을_만들고_정한_수상팀을_취소한다() {
        LocalDateTime now = AwardSettingJpaEntity.defaultEndAt(LocalDateTime.now().getYear()).plusDays(1);
        clock.set(now);
        tieDecisionRepository.save(AwardTieDecisionJpaEntity.of(AwardType.WORST, 1, 10L, master.userId(), now));

        service.cancelDecision(master, AwardType.WORST, 1);

        assertThat(tieDecisionRepository.count()).isZero();
        assertThat(settingRepository.findAll()).singleElement().satisfies(saved -> {
            assertThat(saved.getId()).isEqualTo(AwardSettingJpaEntity.SINGLETON_ID);
            assertThat(saved.isPublished(AwardType.WORST)).isFalse();
            assertThat(saved.getUpdatedAt()).isNull();
        });
    }

    @Test
    void 투표_종료_뒤_유예가_지나기_전에는_수상팀을_정할_수_없다() {
        AwardTestFixture fixture = new AwardTestFixture(projectRepository, memberRepository, userRepository, settingRepository);
        Team a = fixture.team("A팀", 1);
        Team b = fixture.team("B팀", 1);
        LocalDateTime endAt = AwardSettingJpaEntity.defaultEndAt(LocalDateTime.now().getYear());
        voteRepository.save(AwardVoteJpaEntity.of(100L, AccountType.STUDENT, AwardType.WORST, 1, a.projectId(), endAt));
        voteRepository.save(AwardVoteJpaEntity.of(101L, AccountType.STUDENT, AwardType.WORST, 1, b.projectId(), endAt));
        CreateAwardWinnerRequest request = new CreateAwardWinnerRequest(AwardType.WORST, 1, b.projectId());

        clock.set(endAt.plus(AwardSettingJpaEntity.WINNER_FINALIZE_GRACE));
        assertThatThrownBy(() -> service.decideWinner(master, request))
                .isInstanceOfSatisfying(AwardException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(AwardErrorCode.VOTING_NOT_ENDED));
        assertThat(tieDecisionRepository.count()).isZero();

        clock.set(endAt.plus(AwardSettingJpaEntity.WINNER_FINALIZE_GRACE).plusSeconds(1));
        assertThat(service.decideWinner(master, request).winnerProjectIds()).containsExactly(b.projectId());
    }
}
