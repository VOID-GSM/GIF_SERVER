package com.example.gifserverv2.domain.retrospective.service;

import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.context.event.ApplicationEvents;
import com.example.gifserverv2.domain.push.event.PushAfterCommitEvent;
import com.example.gifserverv2.domain.push.entity.PushMessageTemplate;
import com.example.gifserverv2.global.file.FileStorageService;
import com.example.gifserverv2.domain.engagement.dto.response.LikeResponse;
import com.example.gifserverv2.domain.retrospective.dto.request.CreateCommentReportRequest;
import com.example.gifserverv2.domain.retrospective.dto.request.CreateRetrospectiveCommentRequest;
import com.example.gifserverv2.domain.retrospective.dto.request.CreateRetrospectiveRequest;
import com.example.gifserverv2.domain.retrospective.dto.request.RetrospectivePatchRequest;
import com.example.gifserverv2.domain.retrospective.dto.request.RetrospectiveSort;
import com.example.gifserverv2.domain.retrospective.dto.response.DetailRetrospectiveResponse;
import com.example.gifserverv2.domain.retrospective.dto.response.GetMyLikedRetrospectivePageResponse;
import com.example.gifserverv2.domain.retrospective.dto.response.GetMyLikedRetrospectiveResponse;
import com.example.gifserverv2.domain.retrospective.dto.response.GetReportedCommentPageResponse;
import com.example.gifserverv2.domain.retrospective.dto.response.GetReportedCommentResponse;
import com.example.gifserverv2.domain.retrospective.dto.response.GetRetrospectiveCommentPageResponse;
import com.example.gifserverv2.domain.retrospective.dto.response.GetRetrospectiveCommentResponse;
import com.example.gifserverv2.domain.retrospective.dto.response.ListRetrospectiveResponse;
import com.example.gifserverv2.domain.retrospective.entity.CommentReportReason;
import com.example.gifserverv2.domain.retrospective.entity.RetrospectiveCategory;
import com.example.gifserverv2.domain.retrospective.entity.RetrospectiveCommentJpaEntity;
import com.example.gifserverv2.domain.retrospective.entity.RetrospectiveCommentReportJpaEntity;
import com.example.gifserverv2.domain.retrospective.entity.RetrospectiveLikeJpaEntity;
import com.example.gifserverv2.domain.retrospective.entity.Retrospective;
import com.example.gifserverv2.domain.retrospective.entity.RetrospectiveVisibility;
import com.example.gifserverv2.domain.retrospective.repository.RetrospectiveCommentJpaRepository;
import com.example.gifserverv2.domain.retrospective.repository.RetrospectiveCommentLikeJpaRepository;
import com.example.gifserverv2.domain.retrospective.repository.RetrospectiveCommentReportJpaRepository;
import com.example.gifserverv2.domain.retrospective.repository.RetrospectiveLikeJpaRepository;
import com.example.gifserverv2.domain.retrospective.repository.RetrospectiveRepository;
import com.example.gifserverv2.domain.user.entity.AccountType;
import com.example.gifserverv2.domain.user.entity.AdminRole;
import com.example.gifserverv2.domain.user.entity.Role;
import com.example.gifserverv2.domain.user.entity.UserEntity;
import com.example.gifserverv2.domain.user.repository.UserRepository;
import com.example.gifserverv2.global.security.AuthenticatedUser;
import com.example.gifserverv2.domain.user.service.PublicProfileGuard;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

@DataJpaTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect"
})
@Import({RetrospectiveService.class, RetrospectiveLikeService.class, RetrospectiveCommentService.class,
        AdminRetrospectiveCommentService.class, RetrospectiveAccessGuard.class, PublicProfileGuard.class,
        RetrospectiveReactionNotifier.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@RecordApplicationEvents
class RetrospectiveEngagementTest {

    private static final AuthenticatedUser VOID = caller(Role.ADMIN, AdminRole.VOID);

    @Autowired RetrospectiveService retrospectiveService;
    @MockitoBean FileStorageService fileStorageService;
    @Autowired RetrospectiveLikeService likeService;
    @Autowired RetrospectiveCommentService commentService;
    @Autowired AdminRetrospectiveCommentService adminService;
    @Autowired RetrospectiveRepository retrospectiveRepository;
    @Autowired RetrospectiveLikeJpaRepository likeRepository;
    @Autowired RetrospectiveCommentJpaRepository commentRepository;
    @Autowired RetrospectiveCommentLikeJpaRepository commentLikeRepository;
    @Autowired RetrospectiveCommentReportJpaRepository reportRepository;
    @Autowired UserRepository userRepository;
    @Autowired ApplicationEvents events;

    private Long authorId;
    private Long readerId;
    private Long otherId;
    private Long postId;
    private Long privateId;

    @BeforeEach
    void setUp() {
        authorId = user("a", "글쓴이", "2101");
        readerId = user("b", "독자", "2102");
        otherId = user("c", "다른독자", "2103");
        postId = post(RetrospectiveVisibility.PUBLIC);
        privateId = post(RetrospectiveVisibility.PRIVATE);
    }

    @AfterEach
    void tearDown() {
        reportRepository.deleteAll();
        commentLikeRepository.deleteAll();
        commentRepository.deleteAll();
        likeRepository.deleteAll();
        retrospectiveRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    void 인기순은_좋아요가_많은_글부터_나오고_취소하면_순위가_내려간다() {
        Long second = post(RetrospectiveVisibility.PUBLIC);
        Long third = post(RetrospectiveVisibility.PUBLIC);
        likeService.toggleLike(readerId, second);
        likeService.toggleLike(otherId, second);
        likeService.toggleLike(readerId, third);

        assertThat(likeSortedIds()).containsExactly(second, third, privateId, postId);
        assertThat(retrospectiveRepository.findById(second).orElseThrow().getLikeCount()).isEqualTo(2);

        likeService.toggleLike(readerId, second);
        likeService.toggleLike(otherId, second);
        likeService.toggleLike(authorId, postId);
        assertThat(likeSortedIds()).containsExactly(third, postId, second, privateId);
        assertThat(retrospectiveRepository.findById(second).orElseThrow().getLikeCount()).isZero();
    }

    private List<Long> likeSortedIds() {
        return retrospectiveService.getList(authorId, null, null, RetrospectiveSort.LIKE, false, false, PageRequest.of(0, 20))
                .getContent().stream().map(ListRetrospectiveResponse::id).toList();
    }

    private List<PushAfterCommitEvent> pushes() {
        return events.stream(PushAfterCommitEvent.class).toList();
    }

    @Test
    void 남이_내_기록에_좋아요를_누르면_작성자에게_알리고_본인_좋아요와_취소는_알리지_않는다() {
        likeService.toggleLike(authorId, postId);
        assertThat(pushes()).isEmpty();

        likeService.toggleLike(readerId, postId);
        likeService.toggleLike(readerId, postId);
        likeService.toggleLike(readerId, postId);

        assertThat(pushes()).singleElement().satisfies(push -> {
            assertThat(push.userIds()).containsExactly(authorId);
            assertThat(push.template()).isEqualTo(PushMessageTemplate.RETROSPECTIVE_LIKED);
            assertThat(push.body()).isEqualTo("독자 님이 '회고' 활동 기록에 좋아요를 눌렀습니다.");
            assertThat(push.targetUrl()).isEqualTo("/retrospective/" + postId);
        });
    }

    @Test
    void 남이_댓글을_달면_기록_작성자에게_알리고_내_글에_단_댓글은_알리지_않는다() {
        comment(authorId, "내 댓글");
        assertThat(pushes()).isEmpty();

        comment(readerId, "  정리가\n잘 되어 있네요  ");

        assertThat(pushes()).singleElement().satisfies(push -> {
            assertThat(push.userIds()).containsExactly(authorId);
            assertThat(push.template()).isEqualTo(PushMessageTemplate.RETROSPECTIVE_COMMENTED);
            assertThat(push.body()).isEqualTo("독자 님이 '회고' 활동 기록에 댓글을 남겼습니다: 정리가 잘 되어 있네요");
            assertThat(push.targetUrl()).isEqualTo("/retrospective/" + postId);
        });
    }

    @Test
    void 남이_내_댓글에_좋아요를_누르면_댓글_작성자에게_알린다() {
        Long commentId = comment(readerId, "댓글");
        events.clear();

        likeService.toggleCommentLike(readerId, postId, commentId);
        assertThat(pushes()).isEmpty();

        likeService.toggleCommentLike(otherId, postId, commentId);
        assertThat(pushes()).singleElement().satisfies(push -> {
            assertThat(push.userIds()).containsExactly(readerId);
            assertThat(push.template()).isEqualTo(PushMessageTemplate.RETROSPECTIVE_COMMENT_LIKED);
            assertThat(push.body()).isEqualTo("다른독자 님이 내 댓글에 좋아요를 눌렀습니다: 댓글");
            assertThat(push.targetUrl()).isEqualTo("/retrospective/" + postId);
        });
    }

    @Test
    void 좋아요를_누르면_추가되고_다시_누르면_취소되며_본인_글에도_누를_수_있다() {
        assertThat(likeService.toggleLike(readerId, postId)).isEqualTo(new LikeResponse(true, 1));
        assertThat(likeService.toggleLike(authorId, postId)).isEqualTo(new LikeResponse(true, 2));
        assertThat(likeService.toggleLike(readerId, postId)).isEqualTo(new LikeResponse(false, 1));
    }

    @Test
    void 같은_사용자가_동시에_좋아요를_두_번_눌러도_오류_없이_취소_상태가_된다() throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        List<Future<LikeResponse>> results = new ArrayList<>();
        try {
            for (int i = 0; i < 2; i++) {
                results.add(executor.submit(() -> {
                    start.await();
                    return likeService.toggleLike(readerId, postId);
                }));
            }
            start.countDown();
            List<Boolean> liked = new ArrayList<>();
            for (Future<LikeResponse> result : results) {
                liked.add(result.get(30, TimeUnit.SECONDS).liked());
            }
            assertThat(liked).containsExactlyInAnyOrder(true, false);
        } finally {
            executor.shutdownNow();
        }
        assertThat(likeRepository.count()).isZero();
    }

    @Test
    void 목록과_상세에_좋아요_수와_내_좋아요와_보이는_댓글_수가_나온다() {
        likeService.toggleLike(readerId, postId);
        likeService.toggleLike(otherId, postId);
        comment(readerId, "보이는 댓글");
        adminService.hide(VOID, comment(readerId, "숨긴 댓글"));
        commentService.deleteComment(readerId, false, postId, comment(readerId, "지운 댓글"));

        DetailRetrospectiveResponse detail = retrospectiveService.getDetail(readerId, postId);
        assertThat(detail).extracting(DetailRetrospectiveResponse::likeCount, DetailRetrospectiveResponse::liked,
                DetailRetrospectiveResponse::commentCount).containsExactly(2L, true, 1L);

        assertThat(retrospectiveService.getList(authorId, null, null, null, false, false, PageRequest.of(0, 10)))
                .extracting(ListRetrospectiveResponse::id, ListRetrospectiveResponse::likeCount,
                        ListRetrospectiveResponse::liked, ListRetrospectiveResponse::commentCount)
                .containsExactlyInAnyOrder(tuple(postId, 2L, false, 1L), tuple(privateId, 0L, false, 0L));
    }

    @Test
    void 댓글은_앞뒤_공백을_지워_저장하고_작성자_정보와_함께_돌려준다() {
        GetRetrospectiveCommentResponse created = commentService.createComment(readerId, postId,
                new CreateRetrospectiveCommentRequest("  잘 봤어요  "));

        assertThat(created.content()).isEqualTo("잘 봤어요");
        assertThat(created.isMine()).isTrue();
        assertThat(created.author().name()).isEqualTo("독자");
        assertThat(created.author().accountType()).isEqualTo(AccountType.STUDENT);
        assertThat(commentService.getComments(otherId, postId, null, 20).content().get(0).isMine()).isFalse();
    }

    @Test
    void 댓글_목록은_최신순으로_커서로_이어서_조회한다() {
        Long first = comment(readerId, "1");
        Long second = comment(otherId, "2");
        Long third = comment(readerId, "3");

        GetRetrospectiveCommentPageResponse page = commentService.getComments(readerId, postId, null, 2);
        assertThat(page.content()).extracting(GetRetrospectiveCommentResponse::id).containsExactly(third, second);
        assertThat(page.hasNext()).isTrue();
        assertThat(page.nextCursor()).isEqualTo(second);
        assertThat(page.totalElements()).isEqualTo(3);

        GetRetrospectiveCommentPageResponse last = commentService.getComments(readerId, postId, page.nextCursor(), 2);
        assertThat(last.content()).extracting(GetRetrospectiveCommentResponse::id).containsExactly(first);
        assertThat(last.hasNext()).isFalse();
        assertThat(last.nextCursor()).isNull();
    }

    @Test
    void 댓글이_없으면_빈_목록이다() {
        GetRetrospectiveCommentPageResponse page = commentService.getComments(readerId, postId, null, 20);
        assertThat(page.content()).isEmpty();
        assertThat(page.totalElements()).isZero();
        assertThat(page.nextCursor()).isNull();
    }

    @Test
    void 댓글은_1분에_5개까지만_쓸_수_있고_지운_댓글도_센다() {
        for (int i = 0; i < 5; i++) {
            commentService.deleteComment(readerId, false, postId, comment(readerId, "댓글" + i));
        }
        assertStatus(() -> comment(readerId, "여섯 번째"), HttpStatus.TOO_MANY_REQUESTS);
        assertThat(comment(otherId, "다른 사용자")).isNotNull();
    }

    @Test
    void 본인_댓글만_지울_수_있고_선생님은_모두_지울_수_있다() {
        Long mine = comment(readerId, "내 댓글");
        Long target = comment(readerId, "선생님이 지울 댓글");

        assertStatus(() -> commentService.deleteComment(otherId, false, postId, mine), HttpStatus.FORBIDDEN);
        assertStatus(() -> commentService.deleteComment(readerId, false, privateId, mine), HttpStatus.NOT_FOUND);

        commentService.deleteComment(readerId, false, postId, mine);
        commentService.deleteComment(otherId, true, postId, target);

        assertStatus(() -> commentService.deleteComment(readerId, false, postId, mine), HttpStatus.NOT_FOUND);
        assertThat(commentService.getComments(readerId, postId, null, 20).content()).isEmpty();
    }

    @Test
    void 댓글_좋아요는_댓글마다_따로_세고_목록에_내_좋아요가_나온다() {
        Long liked = comment(readerId, "좋아요 받는 댓글");
        Long plain = comment(readerId, "그냥 댓글");
        assertThat(likeService.toggleCommentLike(readerId, postId, liked)).isEqualTo(new LikeResponse(true, 1));
        assertThat(likeService.toggleCommentLike(otherId, postId, liked)).isEqualTo(new LikeResponse(true, 2));
        assertThat(likeService.toggleCommentLike(otherId, postId, liked)).isEqualTo(new LikeResponse(false, 1));

        assertThat(commentService.getComments(readerId, postId, null, 20).content())
                .extracting(GetRetrospectiveCommentResponse::id, GetRetrospectiveCommentResponse::likeCount,
                        GetRetrospectiveCommentResponse::liked)
                .containsExactly(tuple(plain, 0L, false), tuple(liked, 1L, true));
    }

    @Test
    void 숨기거나_지운_댓글과_다른_기록의_댓글에는_좋아요와_신고를_할_수_없다() {
        Long hidden = comment(readerId, "숨김");
        adminService.hide(VOID, hidden);
        Long deleted = comment(readerId, "삭제");
        commentService.deleteComment(readerId, false, postId, deleted);
        Long visible = comment(readerId, "보임");
        Long anotherPost = post(RetrospectiveVisibility.PUBLIC);

        for (Long commentId : List.of(hidden, deleted)) {
            assertStatus(() -> likeService.toggleCommentLike(otherId, postId, commentId), HttpStatus.NOT_FOUND);
            assertStatus(() -> report(otherId, commentId), HttpStatus.NOT_FOUND);
        }
        assertStatus(() -> likeService.toggleCommentLike(otherId, anotherPost, visible), HttpStatus.NOT_FOUND);
        assertStatus(() -> commentService.reportComment(otherId, anotherPost, visible,
                new CreateCommentReportRequest(CommentReportReason.SPAM, null)), HttpStatus.NOT_FOUND);
    }

    @Test
    void 비공개_기록은_작성자만_반응할_수_있고_임시_저장_기록은_404다() {
        Long draftId = retrospectiveService.createDraft(authorId, new RetrospectivePatchRequest(null, null, "임시", "본문", null, null));
        CreateRetrospectiveCommentRequest request = new CreateRetrospectiveCommentRequest("댓글");

        assertStatus(() -> likeService.toggleLike(readerId, privateId), HttpStatus.FORBIDDEN);
        assertStatus(() -> commentService.getComments(readerId, privateId, null, 20), HttpStatus.FORBIDDEN);
        assertStatus(() -> commentService.createComment(readerId, privateId, request), HttpStatus.FORBIDDEN);
        assertThat(likeService.toggleLike(authorId, privateId).liked()).isTrue();
        assertThat(commentService.createComment(authorId, privateId, request).isMine()).isTrue();

        for (Long id : List.of(draftId, 999_999L)) {
            assertStatus(() -> likeService.toggleLike(authorId, id), HttpStatus.NOT_FOUND);
            assertStatus(() -> commentService.createComment(authorId, id, request), HttpStatus.NOT_FOUND);
            assertStatus(() -> commentService.getComments(authorId, id, null, 20), HttpStatus.NOT_FOUND);
        }
    }

    @Test
    void 신고는_댓글마다_한_번만_할_수_있고_본인_댓글은_신고할_수_없다() {
        Long commentId = comment(readerId, "신고될 댓글");

        report(otherId, commentId);

        assertStatus(() -> report(otherId, commentId), HttpStatus.CONFLICT);
        assertStatus(() -> report(readerId, commentId), HttpStatus.BAD_REQUEST);
        assertThat(reportRepository.count()).isEqualTo(1);
        assertThat(commentService.getComments(authorId, postId, null, 20).content()).hasSize(1);
    }

    @Test
    void 신고된_댓글은_최근_신고순으로_나오고_삭제하면_빠진다() {
        Long first = comment(readerId, "먼저 신고됨");
        Long second = comment(readerId, "나중에 신고됨");
        comment(readerId, "신고 없음");
        commentService.reportComment(authorId, postId, first, new CreateCommentReportRequest(CommentReportReason.OTHER, " 내용 "));
        report(authorId, second);
        report(otherId, first);
        adminService.hide(VOID, first);

        GetReportedCommentPageResponse page = adminService.getReportedComments(VOID, 1, 1);
        assertThat(page.totalElements()).isEqualTo(2);
        assertThat(page.hasNext()).isTrue();
        assertThat(page.content()).singleElement().satisfies(reported -> {
            assertThat(reported.id()).isEqualTo(first);
            assertThat(reported.hidden()).isTrue();
            assertThat(reported.reportCount()).isEqualTo(2);
            assertThat(reported.reports())
                    .extracting(GetReportedCommentResponse.CommentReport::reporterId,
                            GetReportedCommentResponse.CommentReport::reporterName,
                            GetReportedCommentResponse.CommentReport::reason, GetReportedCommentResponse.CommentReport::detail)
                    .containsExactly(tuple(otherId, "다른독자", CommentReportReason.ABUSE, null),
                            tuple(authorId, "글쓴이", CommentReportReason.OTHER, "내용"));
        });

        adminService.delete(VOID, first);
        assertThat(adminService.getReportedComments(VOID, 1, 20).content())
                .extracting(GetReportedCommentResponse::id).containsExactly(second);
        assertStatus(() -> adminService.unhide(VOID, first), HttpStatus.NOT_FOUND);
    }

    @Test
    void 신고자를_찾을_수_없으면_신고자_이름은_null이다() {
        Long commentId = comment(readerId, "댓글");
        report(otherId, commentId);
        reportRepository.save(new RetrospectiveCommentReportJpaEntity(commentId, 9999L, CommentReportReason.SPAM, null));

        assertThat(adminService.getReportedComments(VOID, 1, 20).content()).singleElement()
                .satisfies(reported -> assertThat(reported.reports())
                        .extracting(GetReportedCommentResponse.CommentReport::reporterId,
                                GetReportedCommentResponse.CommentReport::reporterName)
                        .containsExactly(tuple(9999L, null), tuple(otherId, "다른독자")));
    }

    @Test
    void 숨김을_해제하면_댓글이_다시_보인다() {
        Long commentId = comment(readerId, "댓글");
        adminService.hide(VOID, commentId);
        assertThat(commentService.getComments(readerId, postId, null, 20).content()).isEmpty();

        adminService.unhide(VOID, commentId);
        assertThat(commentService.getComments(readerId, postId, null, 20).content()).hasSize(1);
    }

    @Test
    void 기록을_삭제하면_그_기록의_댓글_좋아요_신고만_함께_지운다() {
        Long otherPost = post(RetrospectiveVisibility.PUBLIC);
        for (Long id : List.of(postId, otherPost)) {
            likeService.toggleLike(readerId, id);
            Long commentId = commentService.createComment(readerId, id, new CreateRetrospectiveCommentRequest("댓글")).id();
            likeService.toggleCommentLike(otherId, id, commentId);
            commentService.reportComment(otherId, id, commentId, new CreateCommentReportRequest(CommentReportReason.SPAM, null));
        }

        retrospectiveService.delete(authorId, postId);

        assertThat(List.of(likeRepository.count(), commentRepository.count(), commentLikeRepository.count(), reportRepository.count()))
                .containsOnly(1L);
        assertThat(retrospectiveService.getDetail(readerId, otherPost).likeCount()).isEqualTo(1);
        assertStatus(() -> retrospectiveService.delete(readerId, otherPost), HttpStatus.FORBIDDEN);
    }

    @Test
    void 좋아요한_기록을_누른_최신순으로_목록_항목과_누른_시각과_함께_준다() {
        Long older = post(RetrospectiveVisibility.PUBLIC);
        Instant base = Instant.parse("2026-12-31T00:00:00Z");
        // 나중에 쓴 글에 먼저 누르면, 누른 순서대로 나온다
        like(postId, readerId, base.plusSeconds(20));
        like(older, readerId, base.plusSeconds(10));
        like(postId, otherId, base.plusSeconds(30));

        GetMyLikedRetrospectivePageResponse page = retrospectiveService.getMyLikedList(readerId, 1, 20);

        assertThat(page.content()).extracting(r -> r.retrospective().id()).containsExactly(postId, older);
        assertThat(page.totalElements()).isEqualTo(2);
        assertThat(page.hasNext()).isFalse();
        GetMyLikedRetrospectiveResponse top = page.content().get(0);
        assertThat(top.likedAt()).isEqualTo(base.plusSeconds(20));
        assertThat(top.retrospective().title()).isEqualTo("회고");
        assertThat(top.retrospective().authorName()).isEqualTo("글쓴이");
        assertThat(top.retrospective().likeCount()).isEqualTo(2);
        assertThat(top.retrospective().liked()).isTrue();
        assertThat(top.retrospective().isMine()).isFalse();
    }

    @Test
    void 임시_저장_기록과_지금_볼_수_없는_기록은_좋아요한_기록에서_뺀다() {
        Long hiddenId = post(RetrospectiveVisibility.PUBLIC);
        Retrospective hidden = retrospectiveRepository.findById(hiddenId).orElseThrow();
        hidden.hide();
        retrospectiveRepository.save(hidden);
        Long draftId = retrospectiveService.createDraft(authorId, new RetrospectivePatchRequest(
                RetrospectiveCategory.RETROSPECTIVE, RetrospectiveVisibility.PUBLIC, "임시", "내용", null, null));
        Instant base = Instant.parse("2026-12-31T00:00:00Z");
        for (Long id : List.of(postId, privateId, hiddenId, draftId)) {
            like(id, readerId, base);
            like(id, authorId, base);
        }

        assertThat(retrospectiveService.getMyLikedList(readerId, 1, 20).content())
                .extracting(r -> r.retrospective().id()).containsExactly(postId);
        // 작성자는 자기 비공개 기록과 숨긴 기록도 본다. 임시 저장 기록은 빠진다
        GetMyLikedRetrospectivePageResponse mine = retrospectiveService.getMyLikedList(authorId, 1, 20);
        assertThat(mine.content()).extracting(r -> r.retrospective().id())
                .containsExactlyInAnyOrder(postId, privateId, hiddenId);
        assertThat(mine.totalElements()).isEqualTo(3);
    }

    @Test
    void 좋아요한_기록도_페이지_크기만큼_나눠서_주고_목록_항목_필드를_펼쳐서_내려준다() throws Exception {
        List<Long> ids = List.of(postId, post(RetrospectiveVisibility.PUBLIC), post(RetrospectiveVisibility.PUBLIC));
        Instant base = Instant.parse("2026-12-31T00:00:00Z");
        for (int i = 0; i < ids.size(); i++) {
            like(ids.get(i), readerId, base.plusSeconds(i));
        }

        GetMyLikedRetrospectivePageResponse first = retrospectiveService.getMyLikedList(readerId, 0, 2);
        GetMyLikedRetrospectivePageResponse second = retrospectiveService.getMyLikedList(readerId, 2, 2);

        assertThat(first.content()).extracting(r -> r.retrospective().id()).containsExactly(ids.get(2), ids.get(1));
        assertThat(first.totalElements()).isEqualTo(3);
        assertThat(first.hasNext()).isTrue();
        assertThat(second.content()).extracting(r -> r.retrospective().id()).containsExactly(ids.get(0));
        assertThat(second.hasNext()).isFalse();
        assertThat(retrospectiveService.getMyLikedList(otherId, 1, 20).content()).isEmpty();

        JsonNode json = new ObjectMapper().findAndRegisterModules().valueToTree(first.content().get(0));
        assertThat(json.has("retrospective")).isFalse();
        assertThat(json.get("id").asLong()).isEqualTo(ids.get(2));
        assertThat(json.has("summary")).isTrue();
        assertThat(json.has("likedAt")).isTrue();
    }

    private void like(Long retrospectiveId, Long userId, Instant createdAt) {
        RetrospectiveLikeJpaEntity like = new RetrospectiveLikeJpaEntity(retrospectiveId, userId);
        ReflectionTestUtils.setField(like, "createdAt", createdAt);
        likeRepository.save(like);
    }

    private Long comment(Long userId, String content) {
        return commentService.createComment(userId, postId, new CreateRetrospectiveCommentRequest(content)).id();
    }

    private void report(Long userId, Long commentId) {
        commentService.reportComment(userId, postId, commentId, new CreateCommentReportRequest(CommentReportReason.ABUSE, " "));
    }

    private Long post(RetrospectiveVisibility visibility) {
        return retrospectiveService.create(authorId, new CreateRetrospectiveRequest(
                RetrospectiveCategory.RETROSPECTIVE, visibility, "회고", "내용", null, List.of()));
    }

    private Long user(String email, String name, String studentNumber) {
        return userRepository.save(new UserEntity(email + "@gsm.hs.kr", name, studentNumber, Role.USER)).getId();
    }

    @Test
    void 신고_관리는_VOID만_할_수_있고_다른_선생님과_학생은_403이다() {
        Long commentId = comment(readerId, "신고된 댓글");
        List<AuthenticatedUser> others = Stream.of(AdminRole.MASTER, AdminRole.MAJOR_TEACHER, AdminRole.GENERAL_TEACHER, null)
                .map(role -> caller(Role.ADMIN, role)).collect(Collectors.toCollection(ArrayList::new));
        others.add(caller(Role.USER, null));
        others.add(null);

        for (AuthenticatedUser other : others) {
            assertStatus(() -> adminService.getReportedComments(other, 1, 20), HttpStatus.FORBIDDEN);
            assertStatus(() -> adminService.hide(other, commentId), HttpStatus.FORBIDDEN);
            assertStatus(() -> adminService.unhide(other, commentId), HttpStatus.FORBIDDEN);
            assertStatus(() -> adminService.delete(other, commentId), HttpStatus.FORBIDDEN);
        }
        RetrospectiveCommentJpaEntity comment = commentRepository.findById(commentId).orElseThrow();
        assertThat(comment.isHidden()).isFalse();
        assertThat(comment.isDeleted()).isFalse();
    }

    private static AuthenticatedUser caller(Role role, AdminRole adminRole) {
        return new AuthenticatedUser(99L, "user@gsm.hs.kr", "사용자", null, role, adminRole, null, false, null);
    }

    private static void assertStatus(ThrowingCallable call, HttpStatus status) {
        assertThatThrownBy(call).isInstanceOfSatisfying(ResponseStatusException.class,
                e -> assertThat(e.getStatusCode()).isEqualTo(status));
    }
}
