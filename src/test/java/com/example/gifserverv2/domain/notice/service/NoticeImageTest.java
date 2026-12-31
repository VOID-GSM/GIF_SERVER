package com.example.gifserverv2.domain.notice.service;

import com.example.gifserverv2.domain.notice.dto.request.CreateNoticeRequest;
import com.example.gifserverv2.domain.notice.entity.Notice;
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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DataJpaTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
        "app.client-base-url=https://gif.io.kr/"
})
@Import({NoticeService.class, NoticeNotifier.class, PushNotificationEventListener.class, DiscordMentionRoles.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class NoticeImageTest {

    private static final String BASE_URL = "https://api.gif.io.kr/files";
    private static final String INVALID_IMAGE_URL = "이 서버에 업로드한 이미지만 첨부할 수 있습니다.";

    @Autowired NoticeService noticeService;
    @Autowired NoticeRepository noticeRepository;
    @Autowired UserRepository userRepository;
    @Autowired PlatformTransactionManager transactionManager;
    @MockitoBean PushSenderService pushSenderService;
    @MockitoBean DiscordBotService discordBotService;
    @MockitoBean FileStorageService fileStorageService;

    private UserEntity author;

    @BeforeEach
    void setUp() {
        UserEntity teacher = new UserEntity("author@gsm.hs.kr", "작성자", null, Role.ADMIN);
        teacher.updateAdminAdditionalInfo(AdminRole.MASTER, "작성자", null, false);
        author = userRepository.save(teacher);
        when(fileStorageService.isStoredFileUrl(anyString()))
                .thenAnswer(invocation -> invocation.<String>getArgument(0).startsWith(BASE_URL + "/"));
    }

    @AfterEach
    void tearDown() {
        noticeRepository.deleteAll();
        userRepository.deleteAll();
    }

    @ParameterizedTest
    @ValueSource(strings = {"photo.png", "PHOTO.PNG", "a.jpg", "a.jpeg", "a.gif", "a.webp", "a.Jpeg"})
    void 이미지_확장자면_notice_디렉터리에_저장하고_URL을_돌려준다(String filename) {
        MockMultipartFile file = new MockMultipartFile("file", filename, "image/png", new byte[]{1, 2, 3});
        when(fileStorageService.save(file, "notice")).thenReturn(BASE_URL + "/notice/uuid.png");

        String url = noticeService.uploadImage(file);

        assertThat(url).isEqualTo(BASE_URL + "/notice/uuid.png");
        verify(fileStorageService).save(file, "notice");
    }

    @Test
    void 빈_파일은_400이고_저장하지_않는다() {
        assertUploadRejected(new MockMultipartFile("file", "a.png", "image/png", new byte[0]), "이미지 파일이 비어 있습니다.");
        assertUploadRejected(null, "이미지 파일이 비어 있습니다.");
    }

    @Test
    void 확장자가_없으면_400이고_저장하지_않는다() {
        assertUploadRejected(file("noext"), "이미지 파일 확장자가 없습니다.");
        assertUploadRejected(file("a."), "이미지 파일 확장자가 없습니다.");
        assertUploadRejected(new MockMultipartFile("file", null, "image/png", new byte[]{1}), "이미지 파일 확장자가 없습니다.");
    }

    @ParameterizedTest
    @ValueSource(strings = {"x.pdf", "x.svg", "x.bmp", "x.png.exe"})
    void 허용하지_않는_확장자는_400이고_저장하지_않는다(String filename) {
        assertUploadRejected(file(filename), "이미지는 png, jpg, jpeg, gif, webp 파일만 업로드할 수 있습니다.");
    }

    @Test
    void 공지를_작성하면_이미지_URL을_요청_순서대로_저장한다() {
        List<String> urls = List.of(BASE_URL + "/notice/c.png", BASE_URL + "/notice/a.JPG", BASE_URL + "/notice/b.webp");

        Long noticeId = create(urls);

        assertThat(imageUrlsOf(noticeId)).containsExactlyElementsOf(urls);
        assertThat(imagesOfAllNotices()).containsExactly(urls);
    }

    @Test
    void 이미지가_있는_공지는_디스코드에_이미지_URL을_첨부_순서대로_넘긴다() {
        List<String> urls = List.of(BASE_URL + "/notice/c.png", BASE_URL + "/notice/a.JPG", BASE_URL + "/notice/b.webp");

        Long noticeId = create(urls);

        verify(discordBotService).sendNotice(eq("공지 제목"), eq("공지 내용"), eq("https://gif.io.kr/notice/" + noticeId),
                eq(DiscordBotService.DEFAULT_LINK_LABEL), any(), eq(urls));
    }

    @Test
    void 이미지가_없는_공지는_디스코드에_빈_이미지_목록을_넘긴다() {
        create(null);

        verify(discordBotService).sendNotice(any(), any(), any(), any(), any(), eq(List.of()));
    }

    @Test
    void 이미지_URL을_생략하면_빈_목록으로_저장한다() {
        Long noticeId = create(null);

        assertThat(imageUrlsOf(noticeId)).isEmpty();
    }

    @Test
    void 이_서버에_저장된_URL이_아니면_400이고_공지를_저장하지_않는다() {
        assertCreateRejected(List.of(BASE_URL + "/notice/a.png", "https://evil.example.com/a.png"), INVALID_IMAGE_URL);
    }

    @Test
    void 서버_URL이어도_이미지_확장자가_아니면_400이고_공지를_저장하지_않는다() {
        assertCreateRejected(List.of(BASE_URL + "/form/plan.pdf"), INVALID_IMAGE_URL);
        assertCreateRejected(List.of(BASE_URL + "/notice/noext"), INVALID_IMAGE_URL);
    }

    @Test
    void 같은_URL이_중복되면_400이고_공지를_저장하지_않는다() {
        String url = BASE_URL + "/notice/a.png";
        assertCreateRejected(List.of(url, BASE_URL + "/notice/b.png", url), "같은 이미지를 중복으로 첨부할 수 없습니다.");
    }

    private void assertUploadRejected(MockMultipartFile file, String message) {
        assertThatThrownBy(() -> noticeService.uploadImage(file))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> {
                    ResponseStatusException ex = (ResponseStatusException) e;
                    assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(ex.getReason()).isEqualTo(message);
                });
        verify(fileStorageService, never()).save(any(), anyString());
    }

    private void assertCreateRejected(List<String> imageUrls, String message) {
        assertThatThrownBy(() -> create(imageUrls))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> {
                    ResponseStatusException ex = (ResponseStatusException) e;
                    assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(ex.getReason()).isEqualTo(message);
                });
        assertThat(noticeRepository.findAll()).isEmpty();
        verify(discordBotService, never()).sendNotice(any(), any(), any(), any(), any(), any());
        verify(fileStorageService, never()).save(any(), eq("notice"));
    }

    private Long create(List<String> imageUrls) {
        return noticeService.createNotice(auth(author),
                new CreateNoticeRequest("공지 제목", "공지 내용", null, null, null, null, null, imageUrls));
    }

    private List<String> imageUrlsOf(Long noticeId) {
        return new TransactionTemplate(transactionManager).execute(status ->
                new ArrayList<>(noticeRepository.findById(noticeId).orElseThrow().getImageUrls()));
    }

    private List<List<String>> imagesOfAllNotices() {
        return new TransactionTemplate(transactionManager).execute(status ->
                noticeRepository.findAllByOrderByCreatedAtDesc().stream()
                        .map(Notice::getImageUrls)
                        .<List<String>>map(ArrayList::new)
                        .toList());
    }

    private static MockMultipartFile file(String filename) {
        return new MockMultipartFile("file", filename, "application/octet-stream", new byte[]{1});
    }

    private AuthenticatedUser auth(UserEntity user) {
        return new AuthenticatedUser(user.getId(), user.getEmail(), user.getName(), null, user.getRole(),
                user.getAdminRole(), user.getAdminTeam(), false, null);
    }
}
