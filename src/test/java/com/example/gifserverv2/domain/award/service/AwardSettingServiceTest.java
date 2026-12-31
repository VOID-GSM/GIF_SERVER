package com.example.gifserverv2.domain.award.service;

import com.example.gifserverv2.domain.award.dto.request.PatchAwardSettingRequest;
import com.example.gifserverv2.domain.award.dto.response.GetAwardSettingResponse;
import com.example.gifserverv2.domain.award.entity.AwardSettingJpaEntity;
import com.example.gifserverv2.domain.award.repository.AwardSettingJpaRepository;
import com.example.gifserverv2.domain.award.repository.AwardWinnerSnapshotJpaRepository;
import com.example.gifserverv2.domain.score.service.EvaluationPeriodService;
import com.example.gifserverv2.domain.score.service.ScoreSupport;
import com.example.gifserverv2.domain.score.service.JudgingWinnerService;
import com.example.gifserverv2.domain.score.service.ScoreNoticeSnapshotReader;
import com.example.gifserverv2.domain.score.service.TeacherRankVoteService;
import com.example.gifserverv2.domain.user.entity.AdminRole;
import com.example.gifserverv2.global.security.AuthenticatedUser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

import static com.example.gifserverv2.domain.award.service.AwardTestFixture.assertAwardError;
import static com.example.gifserverv2.domain.award.service.AwardTestFixture.student;
import static com.example.gifserverv2.domain.award.service.AwardTestFixture.teacher;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * 테스트 트랜잭션을 끄고 실제로 커밋한다. PATCH 가 저장되는지와 검증 실패 시 저장되지 않는지를 함께 본다.
 */
@DataJpaTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect"
})
@Import({JudgingWinnerService.class, ScoreNoticeSnapshotReader.class, JacksonAutoConfiguration.class,
        AwardSettingService.class, AwardResultService.class, AwardTieDecisionService.class, TeacherRankVoteService.class, EvaluationPeriodService.class,
        ScoreSupport.class, MutableClock.Config.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class AwardSettingServiceTest {

    @Autowired AwardSettingService service;
    @Autowired AwardSettingJpaRepository settingRepository;
    @Autowired AwardWinnerSnapshotJpaRepository snapshotRepository;
    @Autowired MutableClock clock;

    private final AuthenticatedUser master = teacher(1L, AdminRole.MASTER);

    @AfterEach
    void tearDown() {
        clock.reset();
        settingRepository.deleteAll();
        snapshotRepository.deleteAll();
    }

    @Test
    void 저장한_적이_없으면_기본값을_주고_행을_만들지_않는다() {
        GetAwardSettingResponse response = service.getSettings(master);

        assertThat(response.studentEnabled()).isFalse();
        assertThat(response.teacherEnabled()).isFalse();
        assertThat(response.externalEnabled()).isFalse();
        assertThat(response.worstEnabled()).isFalse();
        assertThat(response.popularPublished()).isFalse();
        assertThat(response.worstPublished()).isFalse();
        assertThat(response.showVoteCount()).isFalse();
        assertThat(response.isOpen()).isEqualTo(isWithinDefaultPeriod(LocalDateTime.now()));
        assertThat(response.startAt()).isEqualTo(AwardSettingJpaEntity.defaultStartAt(LocalDateTime.now().getYear()));
        assertThat(response.endAt()).isEqualTo(AwardSettingJpaEntity.defaultEndAt(LocalDateTime.now().getYear()));
        assertThat(response.updatedAt()).isNull();
        assertThat(settingRepository.count()).isZero();
    }

    @Test
    void 부분_수정은_보낸_필드만_바꾸고_빈_본문도_받는다() {
        LocalDateTime now = LocalDateTime.now();
        service.patchSettings(master, new PatchAwardSettingRequest(true, null, null, null,
                now.minusHours(1), now.plusHours(1), null, null, null));
        service.patchSettings(master, new PatchAwardSettingRequest(null, true, null, true,
                null, null, null, null, true));
        GetAwardSettingResponse response = service.patchSettings(master, empty());

        assertThat(response.studentEnabled()).isTrue();
        assertThat(response.teacherEnabled()).isTrue();
        assertThat(response.externalEnabled()).isFalse();
        assertThat(response.worstEnabled()).isTrue();
        assertThat(response.showVoteCount()).isTrue();
        assertThat(response.isOpen()).isTrue();
        assertThat(response.updatedAt()).isNotNull();

        assertThat(settingRepository.findAll()).singleElement().satisfies(saved -> {
            assertThat(saved.getId()).isEqualTo(AwardSettingJpaEntity.SINGLETON_ID);
            assertThat(saved.isStudentEnabled()).isTrue();
            assertThat(saved.isTeacherEnabled()).isTrue();
            assertThat(saved.getStartAt()).isNotNull();
            assertThat(saved.getUpdatedBy()).isEqualTo(master.userId());
        });
        assertThat(service.getSettings(master).teacherEnabled()).isTrue();
    }

    @Test
    void 빈_본문으로_처음_저장해도_기본값_행이_생긴다() {
        service.patchSettings(master, empty());

        assertThat(settingRepository.findAll()).singleElement()
                .satisfies(saved -> assertThat(saved.isStudentEnabled()).isFalse());
    }

    @Test
    void MASTER가_아니면_403이다() {
        assertAwardError(() -> service.getSettings(teacher(2L, AdminRole.GENERAL_TEACHER)),
                HttpStatus.FORBIDDEN, "SETTINGS_FORBIDDEN");
        assertAwardError(() -> service.patchSettings(teacher(3L, AdminRole.VOID), empty()),
                HttpStatus.FORBIDDEN, "SETTINGS_FORBIDDEN");
        assertAwardError(() -> service.patchSettings(student(4L), empty()),
                HttpStatus.FORBIDDEN, "SETTINGS_FORBIDDEN");
        assertThat(settingRepository.count()).isZero();
    }

    @Test
    void 저장할_때_넣지_않은_쪽은_그해_기본값으로_고정해_해가_바뀌어도_기간이_그대로다() {
        clock.set(LocalDateTime.of(2026, 12, 24, 12, 0));
        service.patchSettings(master, period(LocalDateTime.of(2026, 12, 1, 0, 0), null));

        assertThat(settingRepository.findAll()).singleElement().satisfies(saved -> {
            assertThat(saved.getStartAt()).isEqualTo(LocalDateTime.of(2026, 12, 1, 0, 0));
            assertThat(saved.getEndAt()).isEqualTo(LocalDateTime.of(2026, 12, 29, 23, 59, 59));
        });

        clock.set(LocalDateTime.of(2027, 1, 2, 12, 0));
        GetAwardSettingResponse nextYear = service.getSettings(master);
        assertThat(nextYear.endAt()).isEqualTo(LocalDateTime.of(2026, 12, 29, 23, 59, 59));
        assertThat(nextYear.isOpen()).isFalse();
        assertThat(service.patchSettings(master, publish(true, null)).popularPublished()).isTrue();
    }

    @Test
    void 기간_없이_저장된_이전_설정은_다음_해_1월에도_결과를_공개할_수_있다() {
        AwardSettingJpaEntity legacy = AwardSettingJpaEntity.defaults();
        legacy.update(true, true, false, false, null, null, false, false, false, 1L, LocalDateTime.of(2026, 12, 22, 10, 0));
        settingRepository.save(legacy);

        clock.set(LocalDateTime.of(2027, 1, 4, 12, 0));
        GetAwardSettingResponse before = service.getSettings(master);
        assertThat(before.startAt()).isEqualTo(LocalDateTime.of(2026, 12, 28, 10, 0, 0));
        assertThat(before.endAt()).isEqualTo(LocalDateTime.of(2026, 12, 29, 23, 59, 59));
        assertThat(before.isOpen()).isFalse();

        GetAwardSettingResponse published = service.patchSettings(master, publish(true, null));

        assertThat(published.popularPublished()).isTrue();
        assertThat(settingRepository.findAll()).singleElement().satisfies(saved -> {
            assertThat(saved.getStartAt()).isEqualTo(LocalDateTime.of(2026, 12, 28, 10, 0, 0));
            assertThat(saved.getEndAt()).isEqualTo(LocalDateTime.of(2026, 12, 29, 23, 59, 59));
        });
    }

    @Test
    void 빈_본문으로_처음_저장해도_기본_기간이_고정된다() {
        clock.set(LocalDateTime.of(2026, 12, 24, 12, 0));
        service.patchSettings(master, empty());

        assertThat(settingRepository.findAll()).singleElement().satisfies(saved -> {
            assertThat(saved.getStartAt()).isEqualTo(LocalDateTime.of(2026, 12, 28, 10, 0));
            assertThat(saved.getEndAt()).isEqualTo(LocalDateTime.of(2026, 12, 29, 23, 59, 59));
        });
    }

    @Test
    void 시작만_넣으면_기본_종료_시각과_비교해_늦으면_400이다() {
        int year = LocalDateTime.now().getYear();
        assertAwardError(() -> service.patchSettings(master, period(LocalDateTime.of(year, 12, 30, 0, 0), null)),
                HttpStatus.BAD_REQUEST, "INVALID_VOTING_PERIOD");

        GetAwardSettingResponse saved = service.patchSettings(master, period(LocalDateTime.of(year, 12, 1, 0, 0), null));
        assertThat(saved.startAt()).isEqualTo(LocalDateTime.of(year, 12, 1, 0, 0));
        assertThat(saved.endAt()).isEqualTo(AwardSettingJpaEntity.defaultEndAt(year));
    }

    @Test
    void 시작이_종료보다_늦거나_같으면_400이고_저장하지_않는다() {
        LocalDateTime t = LocalDateTime.now().plusDays(1).withNano(0);
        assertAwardError(() -> service.patchSettings(master, period(t, t)),
                HttpStatus.BAD_REQUEST, "INVALID_VOTING_PERIOD");

        service.patchSettings(master, period(t, t.plusHours(2)));
        assertAwardError(() -> service.patchSettings(master,
                        new PatchAwardSettingRequest(true, null, null, null, t.plusHours(3), null, null, null, null)),
                HttpStatus.BAD_REQUEST, "INVALID_VOTING_PERIOD");

        assertThat(settingRepository.findAll()).singleElement().satisfies(saved -> {
            assertThat(saved.getStartAt()).isEqualTo(t);
            assertThat(saved.isStudentEnabled()).isFalse();
        });
    }

    @Test
    void 투표_시작_전과_투표_중에도_결과를_공개할_수_있고_공개_중에_종료_시각을_미래로_옮길_수_있다() {
        LocalDateTime now = LocalDateTime.now();
        service.patchSettings(master, period(now.plusHours(1), now.plusHours(2)));
        assertThat(service.patchSettings(master, publish(true, null)).popularPublished()).isTrue();

        service.patchSettings(master, period(now.minusHours(1), now.plusHours(1)));
        GetAwardSettingResponse published = service.patchSettings(master, publish(null, true));
        assertThat(published.popularPublished()).isTrue();
        assertThat(published.worstPublished()).isTrue();
        assertThat(published.isOpen()).isTrue();

        service.patchSettings(master, period(now.minusHours(2), now.minusHours(1)));
        GetAwardSettingResponse reopened = service.patchSettings(master, period(null, now.plusHours(1)));
        assertThat(reopened.isOpen()).isTrue();
        assertThat(reopened.popularPublished()).isTrue();
    }

    private static PatchAwardSettingRequest empty() {
        return new PatchAwardSettingRequest(null, null, null, null, null, null, null, null, null);
    }

    private static PatchAwardSettingRequest period(LocalDateTime startAt, LocalDateTime endAt) {
        return new PatchAwardSettingRequest(null, null, null, null, startAt, endAt, null, null, null);
    }

    private static PatchAwardSettingRequest publish(Boolean popular, Boolean worst) {
        return new PatchAwardSettingRequest(null, null, null, null, null, null, popular, worst, null);
    }

    private static boolean isWithinDefaultPeriod(LocalDateTime now) {
        return !now.isBefore(AwardSettingJpaEntity.defaultStartAt(now.getYear()))
                && !now.isAfter(AwardSettingJpaEntity.defaultEndAt(now.getYear()));
    }
}
