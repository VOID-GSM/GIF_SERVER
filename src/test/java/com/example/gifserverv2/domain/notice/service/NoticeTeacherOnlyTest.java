package com.example.gifserverv2.domain.notice.service;

import com.example.gifserverv2.domain.notice.dto.request.CreateNoticeRequest;
import com.example.gifserverv2.domain.notice.dto.response.ListNoticeResponse;
import com.example.gifserverv2.domain.notice.repository.NoticeRepository;
import com.example.gifserverv2.domain.push.listener.PushNotificationEventListener;
import com.example.gifserverv2.domain.push.service.PushSenderService;
import com.example.gifserverv2.domain.user.entity.AdminRole;
import com.example.gifserverv2.domain.user.entity.Role;
import com.example.gifserverv2.domain.user.entity.UserEntity;
import com.example.gifserverv2.domain.user.repository.UserRepository;
import com.example.gifserverv2.global.discord.DiscordBotService;
import com.example.gifserverv2.global.discord.DiscordMentionRoles;
import com.example.gifserverv2.global.file.FileStorageService;
import com.example.gifserverv2.global.security.AuthenticatedUser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@DataJpaTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect"
})
@Import({NoticeService.class, NoticeNotifier.class, PushNotificationEventListener.class, DiscordMentionRoles.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class NoticeTeacherOnlyTest {

    @Autowired NoticeService noticeService;
    @Autowired NoticeRepository noticeRepository;
    @Autowired UserRepository userRepository;
    @MockitoBean PushSenderService pushSenderService;
    @MockitoBean DiscordBotService discordBotService;
    @MockitoBean FileStorageService fileStorageService;

    private UserEntity author;
    private UserEntity park;
    private UserEntity student;

    @BeforeEach
    void setUp() {
        author = saveTeacher("author", "작성자", AdminRole.MASTER);
        park = saveTeacher("park", "박선생", AdminRole.GENERAL_TEACHER);
        student = userRepository.save(new UserEntity("student@gsm.hs.kr", "학생", "1101", Role.USER));
    }

    @AfterEach
    void tearDown() {
        noticeRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    void 선생님_전용_공지는_학생_목록에서_빠지고_선생님_목록에는_나온다() {
        Long publicId = create(null, null, null, null);
        Long teacherOnlyId = create(null, null, null, true);

        assertThat(noticeService.getAllNotices(auth(student))).extracting(ListNoticeResponse::id)
                .containsExactly(publicId);
        assertThat(noticeService.getAllNotices(auth(park))).extracting(ListNoticeResponse::id)
                .containsExactlyInAnyOrder(publicId, teacherOnlyId);
        assertThat(noticeService.getAllNotices(auth(park)))
                .filteredOn(n -> n.id().equals(teacherOnlyId))
                .singleElement()
                .satisfies(n -> assertThat(n.teacherOnly()).isTrue());
    }

    @Test
    void 학생이_선생님_전용_공지_상세를_조회하면_없는_공지와_같이_404다() {
        Long teacherOnlyId = create(null, null, null, true);

        assertThatThrownBy(() -> noticeService.getNotice(teacherOnlyId, auth(student)))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> {
                    ResponseStatusException ex = (ResponseStatusException) e;
                    assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
                    assertThat(ex.getReason()).isEqualTo("공지를 찾을 수 없습니다.");
                });
        assertThat(noticeService.getNotice(teacherOnlyId, auth(park)).teacherOnly()).isTrue();
    }

    @Test
    void VOID_운영_계정도_선생님_전용_공지를_볼_수_있다() {
        UserEntity operator = saveTeacher("void", "운영팀", AdminRole.VOID);
        Long publicId = create(null, null, null, null);
        Long teacherOnlyId = create(null, null, null, true);

        assertThat(noticeService.getAllNotices(auth(operator))).extracting(ListNoticeResponse::id)
                .containsExactlyInAnyOrder(publicId, teacherOnlyId);
        assertThat(noticeService.getNotice(teacherOnlyId, auth(operator)).teacherOnly()).isTrue();
    }

    @Test
    void 일반_공지는_학생도_상세를_볼_수_있고_teacherOnly는_false다() {
        Long publicId = create(null, null, null, false);

        assertThat(noticeService.getNotice(publicId, auth(student)).teacherOnly()).isFalse();
    }

    @Test
    void 선생님_전용_공지는_디스코드로_보내지_않고_태그한_선생님에게는_알린다() {
        Long noticeId = create(null, null, List.of(park.getId()), true);

        verify(discordBotService, never()).sendNotice(any(), any(), any(), any(), any(), any());
        verify(pushSenderService).sendBulkNotificationsAsync(eq(List.of(park.getId())), any(), any(),
                eq("/notice/" + noticeId), any());
    }

    @Test
    void 선생님_전용_공지에_대상_학년을_지정하면_400이고_저장하지_않는다() {
        assertRejectedWithStudentTarget(List.of(1), null);
    }

    @Test
    void 선생님_전용_공지에_대상_팀을_지정하면_400이고_저장하지_않는다() {
        assertRejectedWithStudentTarget(null, List.of(1L));
    }

    @Test
    void 선생님_전용_공지에_빈_대상_목록은_허용한다() {
        Long noticeId = create(List.of(), List.of(), null, true);

        assertThat(noticeRepository.findById(noticeId)).isPresent();
    }

    private void assertRejectedWithStudentTarget(List<Integer> grades, List<Long> projectIds) {
        assertThatThrownBy(() -> create(grades, projectIds, null, true))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> {
                    ResponseStatusException ex = (ResponseStatusException) e;
                    assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(ex.getReason()).isEqualTo("선생님 전용 공지에는 대상 학년·팀을 지정할 수 없습니다.");
                });
        assertThat(noticeRepository.findAll()).isEmpty();
        verifyNoInteractions(pushSenderService);
        verify(discordBotService, never()).sendNotice(any(), any(), any(), any(), any(), any());
    }

    private Long create(List<Integer> grades, List<Long> projectIds, List<Long> taggedTeacherIds, Boolean teacherOnly) {
        return noticeService.createNotice(auth(author),
                new CreateNoticeRequest("공지 제목", "공지 내용", grades, projectIds, taggedTeacherIds, null, teacherOnly, null));
    }

    private UserEntity saveTeacher(String id, String name, AdminRole adminRole) {
        UserEntity user = new UserEntity(id + "@gsm.hs.kr", name, null, Role.ADMIN);
        user.updateAdminAdditionalInfo(adminRole, name, null, false);
        return userRepository.save(user);
    }

    private AuthenticatedUser auth(UserEntity user) {
        return new AuthenticatedUser(user.getId(), user.getEmail(), user.getName(), user.getStudentNumber(),
                user.getRole(), user.getAdminRole(), user.getAdminTeam(), false, null);
    }
}
