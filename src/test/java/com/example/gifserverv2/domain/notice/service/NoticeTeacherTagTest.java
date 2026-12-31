package com.example.gifserverv2.domain.notice.service;

import com.example.gifserverv2.domain.notice.dto.request.CreateNoticeRequest;
import com.example.gifserverv2.domain.notice.dto.response.DetailNoticeResponse;
import com.example.gifserverv2.domain.notice.dto.response.GetNoticeTeacherResponse;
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
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

@DataJpaTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
        "app.client-base-url=https://gif.io.kr/"
})
@Import({NoticeService.class, NoticeNotifier.class, PushNotificationEventListener.class, DiscordMentionRoles.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class NoticeTeacherTagTest {

    @Autowired NoticeService noticeService;
    @Autowired NoticeRepository noticeRepository;
    @Autowired UserRepository userRepository;
    @Autowired PlatformTransactionManager transactionManager;
    @MockitoBean PushSenderService pushSenderService;
    @MockitoBean DiscordBotService discordBotService;
    @MockitoBean FileStorageService fileStorageService;

    private UserEntity author;
    private UserEntity park;
    private UserEntity kim;
    private UserEntity student;

    @BeforeEach
    void setUp() {
        author = saveTeacher("author", "작성자", AdminRole.MASTER);
        park = saveTeacher("park", "박선생", AdminRole.GENERAL_TEACHER);
        kim = saveTeacher("kim", "김선생", AdminRole.MAJOR_TEACHER);
        student = userRepository.save(new UserEntity("student@gsm.hs.kr", "학생", "1101", Role.USER));
    }

    @AfterEach
    void tearDown() {
        noticeRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    void 선생님을_태그하면_저장하고_커밋_후_태그된_선생님에게_알린다() {
        Long noticeId = create(List.of(park.getId(), kim.getId()));

        assertThat(noticeRepository.findAll()).hasSize(1);
        assertThat(detail(noticeId).taggedTeachers()).extracting(GetNoticeTeacherResponse::userId)
                .containsExactlyInAnyOrder(park.getId(), kim.getId());
        verify(pushSenderService).sendBulkNotificationsAsync(
                eq(List.of(park.getId(), kim.getId())),
                eq("📢 공지에 태그되었습니다"),
                eq("작성자 선생님이 '공지 제목' 공지에 선생님을 태그했습니다."),
                eq("/notice/" + noticeId),
                eq("notice-teacher-tagged-" + noticeId));
        verifyNoMoreInteractions(pushSenderService);
    }

    @Test
    void 태그가_없으면_알리지_않고_응답은_빈_배열이다() {
        Long noticeId = create(null);
        Long emptyId = create(List.of());

        verifyNoInteractions(pushSenderService);
        assertThat(detail(noticeId).taggedTeachers()).isEmpty();
        assertThat(detail(emptyId).taggedTeachers()).isEmpty();
    }

    @Test
    void 같은_선생님을_중복으로_태그하면_400이고_저장하지_않는다() {
        assertRejected(List.of(park.getId(), park.getId()), "같은 선생님을 중복으로 태그할 수 없습니다.");
    }

    @Test
    void 본인을_태그하면_400이고_저장하지_않는다() {
        assertRejected(List.of(park.getId(), author.getId()), "본인은 태그할 수 없습니다.");
    }

    @Test
    void 존재하지_않는_사용자를_태그하면_400이고_저장하지_않는다() {
        assertRejected(List.of(park.getId(), 999_999L), "존재하지 않는 사용자는 태그할 수 없습니다.");
    }

    @Test
    void 선생님이_아닌_사용자를_태그하면_400이고_저장하지_않는다() {
        assertRejected(List.of(park.getId(), student.getId()), "선생님만 태그할 수 있습니다.");
    }

    @Test
    void 목록과_상세는_태그된_선생님을_이름순으로_반환한다() {
        Long noticeId = create(List.of(park.getId(), kim.getId()));
        create(null);

        List<GetNoticeTeacherResponse> expected = List.of(
                new GetNoticeTeacherResponse(kim.getId(), "김선생"),
                new GetNoticeTeacherResponse(park.getId(), "박선생"));

        assertThat(detail(noticeId).taggedTeachers()).containsExactlyElementsOf(expected);
        List<ListNoticeResponse> list = noticeService.getAllNotices(auth(author));
        assertThat(list).hasSize(2);
        assertThat(list).filteredOn(n -> n.id().equals(noticeId)).singleElement()
                .satisfies(n -> assertThat(n.taggedTeachers()).containsExactlyElementsOf(expected));
        assertThat(list).filteredOn(n -> !n.id().equals(noticeId)).singleElement()
                .satisfies(n -> assertThat(n.taggedTeachers()).isEmpty());
    }

    @Test
    void 태그된_사용자_행이_사라지면_그_항목만_빠진다() {
        Long noticeId = create(List.of(park.getId(), kim.getId()));

        userRepository.delete(park);

        assertThat(detail(noticeId).taggedTeachers())
                .containsExactly(new GetNoticeTeacherResponse(kim.getId(), "김선생"));
    }

    @Test
    void 롤백되면_알리지_않는다() {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            create(List.of(park.getId()));
            verifyNoInteractions(pushSenderService);
            verifyNoInteractions(discordBotService);
            status.setRollbackOnly();
        });

        verifyNoInteractions(pushSenderService);
        verifyNoInteractions(discordBotService);
        assertThat(noticeRepository.findAll()).isEmpty();
    }

    @Test
    void 커밋_후_디스코드_전송이_실패해도_공지는_저장되고_예외가_나지_않는다() {
        doThrow(new RuntimeException("discord down")).when(discordBotService).sendNotice(any(), any(), any(), any(), any(), any());

        Long noticeId = create(List.of(park.getId()));

        assertThat(noticeRepository.findById(noticeId)).isPresent();
        verify(discordBotService).sendNotice(any(), any(), any(), any(), any(), any());
        verify(pushSenderService).sendBulkNotificationsAsync(eq(List.of(park.getId())), any(), any(), any(), any());
    }

    @Test
    void VOID_운영_계정을_태그하면_400이고_저장하지_않는다() {
        UserEntity voidAccount = saveTeacher("void", "운영팀", AdminRole.VOID);

        assertRejected(List.of(park.getId(), voidAccount.getId()), "선생님만 태그할 수 있습니다.");
    }

    @Test
    void 태그할_선생님_목록에서_VOID_운영_계정을_뺀다() {
        saveTeacher("void", "가운영팀", AdminRole.VOID);

        assertThat(noticeService.getTaggableTeachers(author.getId())).containsExactly(
                new GetNoticeTeacherResponse(kim.getId(), "김선생"),
                new GetNoticeTeacherResponse(park.getId(), "박선생"));
    }

    @Test
    void 태그할_선생님_목록은_본인을_빼고_이름순이다() {
        assertThat(noticeService.getTaggableTeachers(author.getId())).containsExactly(
                new GetNoticeTeacherResponse(kim.getId(), "김선생"),
                new GetNoticeTeacherResponse(park.getId(), "박선생"));
    }

    @Test
    void 선생님_전체를_태그하면_본인과_VOID를_뺀_선생님_전원에게_알린다() {
        saveTeacher("void", "운영팀", AdminRole.VOID);

        Long noticeId = create(null, true);

        verify(pushSenderService).sendBulkNotificationsAsync(
                eq(List.of(kim.getId(), park.getId())),
                eq("📢 공지에 태그되었습니다"),
                eq("작성자 선생님이 '공지 제목' 공지에 선생님을 태그했습니다."),
                eq("/notice/" + noticeId),
                eq("notice-teacher-tagged-" + noticeId));
        verifyNoMoreInteractions(pushSenderService);
    }

    @Test
    void 선생님_전체_태그는_응답에_전체로_표시한다() {
        Long noticeId = create(List.of(), true);

        assertThat(detail(noticeId).taggedAllTeachers()).isTrue();
        assertThat(detail(noticeId).taggedTeachers()).isEmpty();
        assertThat(noticeService.getAllNotices(auth(author))).singleElement()
                .satisfies(n -> assertThat(n.taggedAllTeachers()).isTrue());
    }

    @Test
    void 개별_태그면_전체_태그_여부는_false다() {
        Long noticeId = create(List.of(park.getId()), false);

        assertThat(detail(noticeId).taggedAllTeachers()).isFalse();
    }

    @Test
    void 선생님_전체와_개별_태그를_함께_지정하면_400이고_저장하지_않는다() {
        assertThatThrownBy(() -> create(List.of(park.getId()), true))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> {
                    ResponseStatusException ex = (ResponseStatusException) e;
                    assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(ex.getReason()).isEqualTo("선생님 전체 태그와 개별 선생님 태그는 함께 지정할 수 없습니다.");
                });
        assertThat(noticeRepository.findAll()).isEmpty();
        verifyNoInteractions(pushSenderService);
        verify(discordBotService, never()).sendNotice(any(), any(), any(), any(), any(), any());
    }

    @Test
    void 대상_학년과_태그된_선생님에_맞는_디스코드_역할을_멘션한다() {
        Long noticeId = noticeService.createNotice(auth(author),
                new CreateNoticeRequest("공지 제목", "공지 내용", List.of(2, 1, 3), null, List.of(park.getId()), null, null, null));

        verify(discordBotService).sendNotice(eq("공지 제목"), eq("공지 내용"), eq("https://gif.io.kr/notice/" + noticeId),
                eq(DiscordBotService.DEFAULT_LINK_LABEL),
                eq(List.of("1079992043805360170", "1334466986419163187", "758630530261581834")), eq(List.of()));
    }

    @Test
    void 선생님_전체_태그도_선생님_역할을_멘션한다() {
        noticeService.createNotice(auth(author),
                new CreateNoticeRequest("공지 제목", "공지 내용", List.of(1), null, null, true, null, null));

        verify(discordBotService).sendNotice(any(), any(), any(), any(),
                eq(List.of("1079992043805360170", "758630530261581834")), any());
    }

    @Test
    void 대상_학년_없이_선생님_전체만_태그하면_선생님_역할만_멘션한다() {
        create(null, true);

        verify(discordBotService).sendNotice(any(), any(), any(), any(), eq(List.of("758630530261581834")), any());
    }

    @Test
    void 대상_학년_없이_선생님을_개별_태그하면_선생님_역할만_멘션한다() {
        create(List.of(park.getId()));

        verify(discordBotService).sendNotice(any(), any(), any(), any(), eq(List.of("758630530261581834")), any());
    }

    @Test
    void 대상_학년과_태그가_없으면_1_2학년_역할을_멘션한다() {
        create(null);

        verify(discordBotService).sendNotice(any(), any(), any(), any(),
                eq(List.of("1079992043805360170", "1334466986419163187")), any());
    }

    @Test
    void 대상_팀을_지정한_공지는_디스코드로_보내지_않는다() {
        noticeService.createNotice(auth(author),
                new CreateNoticeRequest("공지 제목", "공지 내용", List.of(1), List.of(1L), null, null, null, null));

        verify(discordBotService, never()).sendNotice(any(), any(), any(), any(), any(), any());
    }

    private void assertRejected(List<Long> taggedTeacherIds, String message) {
        assertThatThrownBy(() -> create(taggedTeacherIds))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> {
                    ResponseStatusException ex = (ResponseStatusException) e;
                    assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(ex.getReason()).isEqualTo(message);
                });
        assertThat(noticeRepository.findAll()).isEmpty();
        verifyNoInteractions(pushSenderService);
        verify(discordBotService, never()).sendNotice(any(), any(), any(), any(), any(), any());
    }

    private Long create(List<Long> taggedTeacherIds) {
        return create(taggedTeacherIds, null);
    }

    private Long create(List<Long> taggedTeacherIds, Boolean tagAllTeachers) {
        return noticeService.createNotice(auth(author),
                new CreateNoticeRequest("공지 제목", "공지 내용", null, null, taggedTeacherIds, tagAllTeachers, null, null));
    }

    private DetailNoticeResponse detail(Long noticeId) {
        return noticeService.getNotice(noticeId, auth(author));
    }

    private UserEntity saveTeacher(String id, String name, AdminRole adminRole) {
        UserEntity user = new UserEntity(id + "@gsm.hs.kr", name, null, Role.ADMIN);
        user.updateAdminAdditionalInfo(adminRole, name, null, false);
        return userRepository.save(user);
    }

    private AuthenticatedUser auth(UserEntity user) {
        return new AuthenticatedUser(user.getId(), user.getEmail(), user.getName(), null, user.getRole(),
                user.getAdminRole(), user.getAdminTeam(), false, null);
    }
}
