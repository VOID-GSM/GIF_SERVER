package com.example.gifserverv2.domain.notice.service;

import com.example.gifserverv2.domain.notice.dto.request.CreateNoticeRequest;
import com.example.gifserverv2.domain.notice.dto.response.ListNoticeResponse;
import com.example.gifserverv2.domain.notice.repository.NoticeRepository;
import com.example.gifserverv2.domain.push.listener.PushNotificationEventListener;
import com.example.gifserverv2.domain.push.service.PushSenderService;
import com.example.gifserverv2.domain.user.entity.AdminRole;
import com.example.gifserverv2.domain.user.entity.ClientRole;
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
import static org.mockito.Mockito.verifyNoMoreInteractions;

@DataJpaTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect"
})
@Import({NoticeService.class, NoticeNotifier.class, PushNotificationEventListener.class, DiscordMentionRoles.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class NoticeStudentCouncilTest {

    @Autowired NoticeService noticeService;
    @Autowired NoticeRepository noticeRepository;
    @Autowired UserRepository userRepository;
    @MockitoBean PushSenderService pushSenderService;
    @MockitoBean DiscordBotService discordBotService;
    @MockitoBean FileStorageService fileStorageService;

    private UserEntity teacher;
    private UserEntity park;
    private UserEntity council;
    private UserEntity student;

    @BeforeEach
    void setUp() {
        teacher = saveTeacher("teacher", "작성자", AdminRole.MASTER);
        park = saveTeacher("park", "박선생", AdminRole.GENERAL_TEACHER);
        council = userRepository.save(new UserEntity("council@gsm.hs.kr", "회장", "2101", Role.USER));
        student = userRepository.save(new UserEntity("student@gsm.hs.kr", "학생", "1101", Role.USER));
    }

    @AfterEach
    void tearDown() {
        noticeRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    void 학생회는_선생님_전용_공지를_목록에서_보고_일반_학생은_보지_못한다() {
        Long publicId = create(auth(teacher, false), null, false);
        Long teacherOnlyId = create(auth(teacher, false), null, true);

        assertThat(noticeService.getAllNotices(auth(council, true))).extracting(ListNoticeResponse::id)
                .containsExactlyInAnyOrder(publicId, teacherOnlyId);
        assertThat(noticeService.getAllNotices(auth(student, false))).extracting(ListNoticeResponse::id)
                .containsExactly(publicId);
    }

    @Test
    void 학생회는_선생님_전용_공지_상세를_보고_일반_학생은_404다() {
        Long teacherOnlyId = create(auth(teacher, false), null, true);

        assertThat(noticeService.getNotice(teacherOnlyId, auth(council, true)).teacherOnly()).isTrue();
        assertNotFound(teacherOnlyId, auth(student, false));
    }

    @Test
    void 학생회_claim이_있어도_EXTERNAL은_선생님_전용_공지를_보지_못한다() {
        Long teacherOnlyId = create(auth(teacher, false), null, true);
        AuthenticatedUser external = new AuthenticatedUser(999L, "ext@gmail.com", "외부", null, Role.EXTERNAL,
                null, null, false, null, true);

        assertThat(noticeService.getAllNotices(external)).isEmpty();
        assertNotFound(teacherOnlyId, external);
    }

    @Test
    void 학생회가_선생님을_태그하면_학생회_문구로_알린다() {
        Long noticeId = create(auth(council, true), List.of(park.getId()), false);

        verify(pushSenderService).sendBulkNotificationsAsync(
                eq(List.of(park.getId())),
                eq("📢 공지에 태그되었습니다"),
                eq("학생회 회장 학생이 '공지 제목' 공지에 선생님을 태그했습니다."),
                eq("/notice/" + noticeId),
                eq("notice-teacher-tagged-by-student-council-" + noticeId));
        verifyNoMoreInteractions(pushSenderService);
    }

    @Test
    void 학생회가_전체_선생님을_태그하면_모든_선생님에게_알린다() {
        Long noticeId = noticeService.createNotice(auth(council, true),
                new CreateNoticeRequest("공지 제목", "공지 내용", null, null, null, true, null, null));

        verify(pushSenderService).sendBulkNotificationsAsync(
                eq(List.of(park.getId(), teacher.getId())),
                any(),
                eq("학생회 회장 학생이 '공지 제목' 공지에 선생님을 태그했습니다."),
                eq("/notice/" + noticeId),
                any());
    }

    @Test
    void 학생회가_쓴_선생님_전용_공지는_디스코드로_보내지_않고_학생회가_조회할_수_있다() {
        Long noticeId = create(auth(council, true), null, true);

        verify(discordBotService, never()).sendNotice(any(), any(), any(), any(), any(), any());
        assertThat(noticeService.getNotice(noticeId, auth(council, true)).teacherOnly()).isTrue();
        assertNotFound(noticeId, auth(student, false));
    }

    @Test
    void 선생님이_태그하면_기존_선생님_문구를_그대로_쓴다() {
        Long noticeId = create(auth(teacher, false), List.of(park.getId()), false);

        verify(pushSenderService).sendBulkNotificationsAsync(
                eq(List.of(park.getId())),
                eq("📢 공지에 태그되었습니다"),
                eq("작성자 선생님이 '공지 제목' 공지에 선생님을 태그했습니다."),
                eq("/notice/" + noticeId),
                eq("notice-teacher-tagged-" + noticeId));
    }

    private void assertNotFound(Long noticeId, AuthenticatedUser viewer) {
        assertThatThrownBy(() -> noticeService.getNotice(noticeId, viewer))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> {
                    ResponseStatusException ex = (ResponseStatusException) e;
                    assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
                    assertThat(ex.getReason()).isEqualTo("공지를 찾을 수 없습니다.");
                });
    }

    private Long create(AuthenticatedUser author, List<Long> taggedTeacherIds, boolean teacherOnly) {
        return noticeService.createNotice(author,
                new CreateNoticeRequest("공지 제목", "공지 내용", null, null, taggedTeacherIds, null, teacherOnly, null));
    }

    private UserEntity saveTeacher(String id, String name, AdminRole adminRole) {
        UserEntity user = new UserEntity(id + "@gsm.hs.kr", name, null, Role.ADMIN);
        user.updateAdminAdditionalInfo(adminRole, name, null, false);
        return userRepository.save(user);
    }

    private AuthenticatedUser auth(UserEntity user, boolean studentCouncil) {
        ClientRole clientRole = user.getRole() == Role.USER ? ClientRole.MEMBER : null;
        return new AuthenticatedUser(user.getId(), user.getEmail(), user.getName(), user.getStudentNumber(),
                user.getRole(), user.getAdminRole(), user.getAdminTeam(), false, clientRole, studentCouncil);
    }
}
