package com.example.gifserverv2.domain.retrospective.service;

import com.example.gifserverv2.domain.retrospective.dto.request.CreateRetrospectiveCommentRequest;
import com.example.gifserverv2.domain.retrospective.dto.request.CreateRetrospectiveReportRequest;
import com.example.gifserverv2.domain.retrospective.dto.request.CreateRetrospectiveRequest;
import com.example.gifserverv2.domain.retrospective.dto.request.RetrospectivePatchRequest;
import com.example.gifserverv2.domain.retrospective.dto.response.GetReportedRetrospectivePageResponse;
import com.example.gifserverv2.domain.retrospective.dto.response.GetReportedRetrospectiveResponse;
import com.example.gifserverv2.domain.retrospective.dto.response.ListRetrospectiveResponse;
import com.example.gifserverv2.domain.retrospective.entity.CommentReportReason;
import com.example.gifserverv2.domain.retrospective.entity.RetrospectiveCategory;
import com.example.gifserverv2.domain.retrospective.entity.RetrospectiveVisibility;
import com.example.gifserverv2.domain.retrospective.repository.RetrospectiveReportJpaRepository;
import com.example.gifserverv2.domain.retrospective.repository.RetrospectiveRepository;
import com.example.gifserverv2.domain.user.entity.AdminRole;
import com.example.gifserverv2.domain.user.entity.Role;
import com.example.gifserverv2.domain.user.entity.UserEntity;
import com.example.gifserverv2.domain.user.repository.UserRepository;
import com.example.gifserverv2.domain.user.service.PublicProfileGuard;
import com.example.gifserverv2.global.file.FileStorageService;
import com.example.gifserverv2.global.security.AuthenticatedUser;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.server.ResponseStatusException;

import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

@DataJpaTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect"
})
@Import({RetrospectiveService.class, AdminRetrospectiveService.class, RetrospectiveLikeService.class,
        RetrospectiveCommentService.class, RetrospectiveAccessGuard.class, PublicProfileGuard.class,
        RetrospectiveReactionNotifier.class})
class RetrospectiveReportTest {

    private static final AuthenticatedUser VOID_ADMIN = teacher(AdminRole.VOID);

    @Autowired RetrospectiveService retrospectiveService;
    @Autowired AdminRetrospectiveService adminService;
    @Autowired RetrospectiveLikeService likeService;
    @Autowired RetrospectiveCommentService commentService;
    @Autowired RetrospectiveRepository retrospectiveRepository;
    @Autowired RetrospectiveReportJpaRepository reportRepository;
    @Autowired UserRepository userRepository;
    @MockitoBean FileStorageService fileStorageService;

    Long authorId;
    Long readerId;
    Long otherId;
    Long postId;

    @BeforeEach
    void setUp() {
        authorId = user("a", "글쓴이", "2101");
        readerId = user("b", "독자", "2102");
        otherId = user("c", "다른독자", "2103");
        postId = post(RetrospectiveVisibility.PUBLIC);
    }

    private static AuthenticatedUser teacher(AdminRole adminRole) {
        return new AuthenticatedUser(901L, "t@gsm.hs.kr", "선생님", null, Role.ADMIN, adminRole, null, false, null);
    }

    private Long user(String email, String name, String studentNumber) {
        return userRepository.save(new UserEntity(email + "@gsm.hs.kr", name, studentNumber, Role.USER)).getId();
    }

    private Long post(RetrospectiveVisibility visibility) {
        return retrospectiveService.create(authorId, new CreateRetrospectiveRequest(
                RetrospectiveCategory.RETROSPECTIVE, visibility, "회고", "내용", null, List.of()));
    }

    private void report(Long userId, Long id, CommentReportReason reason, String detail) {
        retrospectiveService.report(userId, id, new CreateRetrospectiveReportRequest(reason, detail));
    }

    private List<Long> listIds(Long viewerId) {
        return retrospectiveService.getList(viewerId, null, null, null, false, false, PageRequest.of(0, 20))
                .getContent().stream().map(ListRetrospectiveResponse::id).toList();
    }

    private static void assertStatus(ThrowingCallable call, HttpStatus status) {
        assertThatThrownBy(call).isInstanceOfSatisfying(ResponseStatusException.class,
                e -> assertThat(e.getStatusCode().value()).isEqualTo(status.value()));
    }

    @Test
    void 공개_기록만_한_번씩_신고할_수_있고_본인_기록은_신고할_수_없다() {
        report(readerId, postId, CommentReportReason.PRIVACY, "  개인정보  ");

        assertThat(reportRepository.findAll()).singleElement().satisfies(r -> {
            assertThat(r.getReporterId()).isEqualTo(readerId);
            assertThat(r.getDetail()).isEqualTo("개인정보");
        });
        assertStatus(() -> report(readerId, postId, CommentReportReason.SPAM, null), HttpStatus.CONFLICT);
        assertStatus(() -> report(authorId, postId, CommentReportReason.SPAM, null), HttpStatus.BAD_REQUEST);

        Long privateId = post(RetrospectiveVisibility.PRIVATE);
        Long draftId = retrospectiveService.createDraft(authorId, new RetrospectivePatchRequest(null, null, "임시", "본문", null, null));
        for (Long id : List.of(privateId, draftId, 9999L)) {
            assertStatus(() -> report(readerId, id, CommentReportReason.SPAM, null), HttpStatus.NOT_FOUND);
        }
        assertThat(reportRepository.count()).isEqualTo(1);
    }

    @Test
    void 신고된_기록은_최근_신고순으로_신고자_이름과_함께_나온다() {
        Long second = post(RetrospectiveVisibility.PUBLIC);
        report(readerId, postId, CommentReportReason.ABUSE, null);
        report(readerId, second, CommentReportReason.SPAM, null);
        report(otherId, postId, CommentReportReason.OTHER, "내용");
        post(RetrospectiveVisibility.PUBLIC);

        GetReportedRetrospectivePageResponse page = adminService.getReportedRetrospectives(VOID_ADMIN, 1, 20);

        assertThat(page.totalElements()).isEqualTo(2);
        assertThat(page.content()).extracting(GetReportedRetrospectiveResponse::id).containsExactly(postId, second);
        GetReportedRetrospectiveResponse first = page.content().get(0);
        assertThat(first.authorId()).isEqualTo(authorId);
        assertThat(first.authorName()).isEqualTo("글쓴이");
        assertThat(first.reportCount()).isEqualTo(2);
        assertThat(first.reports())
                .extracting(GetReportedRetrospectiveResponse.Report::reporterId, GetReportedRetrospectiveResponse.Report::reporterName,
                        GetReportedRetrospectiveResponse.Report::reason, GetReportedRetrospectiveResponse.Report::detail)
                .containsExactly(tuple(otherId, "다른독자", CommentReportReason.OTHER, "내용"),
                        tuple(readerId, "독자", CommentReportReason.ABUSE, null));
    }

    @Test
    void 숨긴_기록은_다른_사람의_목록_상세_반응에서_빠지고_작성자에게만_보인다() {
        Long commentId = commentService.createComment(readerId, postId, new CreateRetrospectiveCommentRequest("댓글")).id();
        report(readerId, postId, CommentReportReason.ABUSE, null);
        adminService.hide(VOID_ADMIN, postId);

        assertThat(listIds(readerId)).doesNotContain(postId);
        assertThat(retrospectiveService.getUserList(readerId, authorId, PageRequest.of(0, 20)).getContent()).isEmpty();
        assertStatus(() -> retrospectiveService.getDetail(readerId, postId), HttpStatus.NOT_FOUND);
        assertStatus(() -> likeService.toggleLike(readerId, postId), HttpStatus.NOT_FOUND);
        assertStatus(() -> likeService.toggleCommentLike(otherId, postId, commentId), HttpStatus.NOT_FOUND);
        assertStatus(() -> commentService.getComments(readerId, postId, null, 20), HttpStatus.NOT_FOUND);
        assertStatus(() -> commentService.createComment(otherId, postId, new CreateRetrospectiveCommentRequest("또")),
                HttpStatus.NOT_FOUND);
        assertStatus(() -> retrospectiveService.toggleBookmark(readerId, postId), HttpStatus.NOT_FOUND);
        assertStatus(() -> report(otherId, postId, CommentReportReason.SPAM, null), HttpStatus.NOT_FOUND);

        assertThat(retrospectiveService.getDetail(authorId, postId).hidden()).isTrue();
        assertThat(retrospectiveService.getList(authorId, null, null, null, false, true, PageRequest.of(0, 20)).getContent())
                .extracting(ListRetrospectiveResponse::id, ListRetrospectiveResponse::hidden)
                .containsExactly(tuple(postId, true));
        assertThat(adminService.getReportedRetrospectives(VOID_ADMIN, 1, 20).content())
                .extracting(GetReportedRetrospectiveResponse::hidden).containsExactly(true);

        adminService.unhide(VOID_ADMIN, postId);
        assertThat(listIds(readerId)).contains(postId);
        assertThat(retrospectiveService.getDetail(readerId, postId).hidden()).isFalse();
    }

    @Test
    void 삭제하면_기록과_신고가_함께_지워진다() {
        report(readerId, postId, CommentReportReason.ABUSE, null);

        adminService.delete(VOID_ADMIN, postId);

        assertThat(retrospectiveRepository.findById(postId)).isEmpty();
        assertThat(reportRepository.count()).isZero();
        assertThat(adminService.getReportedRetrospectives(VOID_ADMIN, 1, 20).content()).isEmpty();
        assertStatus(() -> adminService.hide(VOID_ADMIN, postId), HttpStatus.NOT_FOUND);
    }

    @Test
    void 신고된_기록_관리는_VOID_권한이_아니면_403이고_바꾸지_않는다() {
        report(readerId, postId, CommentReportReason.ABUSE, null);
        AuthenticatedUser student = new AuthenticatedUser(readerId, "b@gsm.hs.kr", "독자", "2102", Role.USER, null, null, false, null);

        for (AuthenticatedUser caller : Arrays.asList(teacher(AdminRole.MASTER), teacher(AdminRole.MAJOR_TEACHER),
                teacher(AdminRole.GENERAL_TEACHER), teacher(null), student, null)) {
            assertStatus(() -> adminService.getReportedRetrospectives(caller, 1, 20), HttpStatus.FORBIDDEN);
            assertStatus(() -> adminService.hide(caller, postId), HttpStatus.FORBIDDEN);
            assertStatus(() -> adminService.unhide(caller, postId), HttpStatus.FORBIDDEN);
            assertStatus(() -> adminService.delete(caller, postId), HttpStatus.FORBIDDEN);
        }

        assertThat(retrospectiveService.getDetail(readerId, postId).hidden()).isFalse();
        assertThat(retrospectiveRepository.findById(postId)).isPresent();
    }
}
