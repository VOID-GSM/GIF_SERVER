package com.example.gifserverv2.domain.retrospective.service;

import com.example.gifserverv2.domain.retrospective.dto.response.GetMyLikedRetrospectiveCommentPageResponse;
import com.example.gifserverv2.domain.retrospective.dto.response.GetMyLikedRetrospectiveCommentResponse;
import com.example.gifserverv2.domain.retrospective.dto.response.GetMyRetrospectiveCommentPageResponse;
import com.example.gifserverv2.domain.retrospective.dto.response.GetMyRetrospectiveCommentResponse;
import com.example.gifserverv2.domain.retrospective.entity.Retrospective;
import com.example.gifserverv2.domain.retrospective.entity.RetrospectiveCategory;
import com.example.gifserverv2.domain.retrospective.entity.RetrospectiveCommentJpaEntity;
import com.example.gifserverv2.domain.retrospective.entity.RetrospectiveCommentLikeJpaEntity;
import com.example.gifserverv2.domain.retrospective.entity.RetrospectiveVisibility;
import com.example.gifserverv2.domain.retrospective.repository.RetrospectiveCommentJpaRepository;
import com.example.gifserverv2.domain.retrospective.repository.RetrospectiveCommentLikeJpaRepository;
import com.example.gifserverv2.domain.retrospective.repository.RetrospectiveRepository;
import com.example.gifserverv2.domain.user.entity.AccountType;
import com.example.gifserverv2.domain.user.entity.Role;
import com.example.gifserverv2.domain.user.entity.UserEntity;
import com.example.gifserverv2.domain.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect"
})
@Import(MyRetrospectiveService.class)
class MyRetrospectiveServiceTest {

    static final Long ME = 1L;
    static final Long OTHER = 2L;
    static final Instant BASE = Instant.parse("2026-12-31T00:00:00Z");

    @Autowired MyRetrospectiveService service;
    @Autowired RetrospectiveRepository retrospectiveRepository;
    @Autowired RetrospectiveCommentJpaRepository commentRepository;
    @Autowired RetrospectiveCommentLikeJpaRepository commentLikeRepository;
    @Autowired UserRepository userRepository;

    Retrospective otherPublic;

    @BeforeEach
    void setUp() {
        otherPublic = post(OTHER, "Redis로 조회수 중복 막기", RetrospectiveVisibility.PUBLIC, false, false);
    }

    @Test
    void 내가_쓴_댓글을_최신순으로_기록_제목과_좋아요_수와_함께_주고_숨긴_댓글은_표시하고_지운_댓글은_뺀다() {
        RetrospectiveCommentJpaEntity first = comment(otherPublic, ME, "첫 댓글", BASE);
        RetrospectiveCommentJpaEntity hidden = comment(otherPublic, ME, "숨겨진 댓글", BASE.plusSeconds(1));
        hidden.hide();
        RetrospectiveCommentJpaEntity deleted = comment(otherPublic, ME, "지운 댓글", BASE.plusSeconds(2));
        deleted.softDelete();
        comment(otherPublic, OTHER, "남의 댓글", BASE.plusSeconds(3));
        RetrospectiveCommentJpaEntity latest = comment(otherPublic, ME, "최신 댓글", BASE.plusSeconds(4));
        commentRepository.flush();
        commentLikeRepository.save(new RetrospectiveCommentLikeJpaEntity(latest.getId(), ME));
        commentLikeRepository.save(new RetrospectiveCommentLikeJpaEntity(latest.getId(), OTHER));

        GetMyRetrospectiveCommentPageResponse page = service.getMyComments(ME, 1, 20);

        assertThat(page.content()).extracting(GetMyRetrospectiveCommentResponse::content)
                .containsExactly("최신 댓글", "숨겨진 댓글", "첫 댓글");
        assertThat(page.totalElements()).isEqualTo(3);
        assertThat(page.hasNext()).isFalse();
        GetMyRetrospectiveCommentResponse top = page.content().get(0);
        assertThat(top.id()).isEqualTo(latest.getId());
        assertThat(top.retrospectiveId()).isEqualTo(otherPublic.getId());
        assertThat(top.retrospectiveTitle()).isEqualTo("Redis로 조회수 중복 막기");
        assertThat(top.likeCount()).isEqualTo(2);
        assertThat(top.hidden()).isFalse();
        assertThat(top.createdAt()).isEqualTo(BASE.plusSeconds(4));
        assertThat(page.content().get(1).hidden()).isTrue();
        assertThat(page.content().get(2).id()).isEqualTo(first.getId());
        assertThat(page.content().get(2).likeCount()).isZero();
    }

    @Test
    void 댓글을_볼_수_없는_기록에_단_댓글은_빼고_내_비공개_기록의_댓글은_준다() {
        comment(post(OTHER, "남의 비공개", RetrospectiveVisibility.PRIVATE, false, false), ME, "남의 비공개 글", BASE);
        comment(post(OTHER, "남의 숨긴 글", RetrospectiveVisibility.PUBLIC, true, false), ME, "남의 숨긴 글", BASE.plusSeconds(1));
        comment(post(ME, "내 임시 저장", RetrospectiveVisibility.PUBLIC, false, true), ME, "임시 저장 글", BASE.plusSeconds(2));
        comment(post(ME, "내 비공개", RetrospectiveVisibility.PRIVATE, false, false), ME, "내 비공개 글", BASE.plusSeconds(3));
        comment(post(ME, "내 숨긴 글", RetrospectiveVisibility.PUBLIC, true, false), ME, "내 숨긴 글", BASE.plusSeconds(4));

        GetMyRetrospectiveCommentPageResponse page = service.getMyComments(ME, 1, 20);

        assertThat(page.content()).extracting(GetMyRetrospectiveCommentResponse::content)
                .containsExactly("내 비공개 글");
        // 숨긴 기록은 작성자에게도 댓글 목록이 404라 뺀다
        assertThat(page.totalElements()).isEqualTo(1);
    }

    @Test
    void 페이지_크기만큼_나눠서_주고_범위를_벗어난_페이지_번호는_보정한다() {
        for (int i = 0; i < 3; i++) {
            comment(otherPublic, ME, "댓글" + i, BASE.plusSeconds(i));
        }

        GetMyRetrospectiveCommentPageResponse first = service.getMyComments(ME, 0, 2);
        GetMyRetrospectiveCommentPageResponse second = service.getMyComments(ME, 2, 2);

        assertThat(first.content()).extracting(GetMyRetrospectiveCommentResponse::content).containsExactly("댓글2", "댓글1");
        assertThat(first.totalElements()).isEqualTo(3);
        assertThat(first.hasNext()).isTrue();
        assertThat(second.content()).extracting(GetMyRetrospectiveCommentResponse::content).containsExactly("댓글0");
        assertThat(second.hasNext()).isFalse();
        assertThat(service.getMyComments(OTHER, 1, 20).content()).isEmpty();
    }

    @Test
    void 좋아요한_댓글을_누른_최신순으로_작성자와_기록_제목과_함께_준다() {
        UserEntity writer = userRepository.save(new UserEntity("writer@gsm.hs.kr", "홍길동", "2101", Role.USER));
        RetrospectiveCommentJpaEntity older = comment(otherPublic, writer.getId(), "먼저 쓴 댓글", BASE);
        RetrospectiveCommentJpaEntity newer = comment(otherPublic, writer.getId(), "나중에 쓴 댓글", BASE.plusSeconds(1));
        // 나중에 쓴 댓글에 먼저 누르면, 누른 순서대로 나온다
        commentLike(newer, ME, BASE.plusSeconds(10));
        commentLike(older, ME, BASE.plusSeconds(20));
        commentLike(older, OTHER, BASE.plusSeconds(30));

        GetMyLikedRetrospectiveCommentPageResponse page = service.getMyLikedComments(ME, 1, 20);

        assertThat(page.content()).extracting(GetMyLikedRetrospectiveCommentResponse::commentId)
                .containsExactly(older.getId(), newer.getId());
        assertThat(page.totalElements()).isEqualTo(2);
        assertThat(page.hasNext()).isFalse();
        GetMyLikedRetrospectiveCommentResponse top = page.content().get(0);
        assertThat(top.content()).isEqualTo("먼저 쓴 댓글");
        assertThat(top.createdAt()).isEqualTo(BASE);
        assertThat(top.likedAt()).isEqualTo(BASE.plusSeconds(20));
        assertThat(top.likeCount()).isEqualTo(2);
        assertThat(top.retrospectiveId()).isEqualTo(otherPublic.getId());
        assertThat(top.retrospectiveTitle()).isEqualTo("Redis로 조회수 중복 막기");
        assertThat(top.author().id()).isEqualTo(writer.getId());
        assertThat(top.author().name()).isEqualTo("홍길동");
        assertThat(top.author().accountType()).isEqualTo(AccountType.STUDENT);
        assertThat(page.content().get(1).likeCount()).isEqualTo(1);
    }

    @Test
    void 숨기거나_지운_댓글과_지금_볼_수_없는_기록의_댓글은_좋아요_목록에서_뺀다() {
        RetrospectiveCommentJpaEntity hidden = comment(otherPublic, OTHER, "숨긴 댓글", BASE);
        hidden.hide();
        RetrospectiveCommentJpaEntity deleted = comment(otherPublic, OTHER, "지운 댓글", BASE);
        deleted.softDelete();
        commentRepository.flush();
        commentLike(hidden, ME, BASE);
        commentLike(deleted, ME, BASE.plusSeconds(1));
        commentLike(comment(post(OTHER, "남의 비공개", RetrospectiveVisibility.PRIVATE, false, false), OTHER, "남의 비공개 글", BASE), ME, BASE.plusSeconds(2));
        commentLike(comment(post(OTHER, "남의 숨긴 글", RetrospectiveVisibility.PUBLIC, true, false), OTHER, "남의 숨긴 글", BASE), ME, BASE.plusSeconds(3));
        commentLike(comment(post(ME, "내 임시 저장", RetrospectiveVisibility.PUBLIC, false, true), OTHER, "임시 저장 글", BASE), ME, BASE.plusSeconds(4));
        commentLike(comment(post(ME, "내 비공개", RetrospectiveVisibility.PRIVATE, false, false), OTHER, "내 비공개 글", BASE), ME, BASE.plusSeconds(5));
        commentLike(comment(post(ME, "내 숨긴 글", RetrospectiveVisibility.PUBLIC, true, false), OTHER, "내 숨긴 글", BASE), ME, BASE.plusSeconds(6));
        commentLike(comment(otherPublic, OTHER, "보이는 댓글", BASE), ME, BASE.plusSeconds(7));

        GetMyLikedRetrospectiveCommentPageResponse page = service.getMyLikedComments(ME, 1, 20);

        assertThat(page.content()).extracting(GetMyLikedRetrospectiveCommentResponse::content)
                .containsExactly("보이는 댓글", "내 숨긴 글", "내 비공개 글");
        assertThat(page.totalElements()).isEqualTo(3);
        // 작성자를 찾을 수 없으면 이름만 남기고 계정 정보는 null 이다
        assertThat(page.content().get(0).author().name()).isEqualTo("홍길동");
        assertThat(page.content().get(0).author().accountType()).isNull();
    }

    @Test
    void 좋아요한_댓글도_페이지_크기만큼_나눠서_준다() {
        for (int i = 0; i < 3; i++) {
            commentLike(comment(otherPublic, OTHER, "댓글" + i, BASE), ME, BASE.plusSeconds(i));
        }

        GetMyLikedRetrospectiveCommentPageResponse first = service.getMyLikedComments(ME, 0, 2);
        GetMyLikedRetrospectiveCommentPageResponse second = service.getMyLikedComments(ME, 2, 2);

        assertThat(first.content()).extracting(GetMyLikedRetrospectiveCommentResponse::content).containsExactly("댓글2", "댓글1");
        assertThat(first.totalElements()).isEqualTo(3);
        assertThat(first.hasNext()).isTrue();
        assertThat(second.content()).extracting(GetMyLikedRetrospectiveCommentResponse::content).containsExactly("댓글0");
        assertThat(second.hasNext()).isFalse();
        assertThat(service.getMyLikedComments(OTHER, 1, 20).content()).isEmpty();
    }

    private Retrospective post(Long userId, String title, RetrospectiveVisibility visibility, boolean hidden, boolean draft) {
        return retrospectiveRepository.save(Retrospective.builder()
                .userId(userId)
                .title(title)
                .content("내용")
                .summary("내용")
                .category(RetrospectiveCategory.RETROSPECTIVE)
                .visibility(visibility)
                .hidden(hidden)
                .isDraft(draft)
                .build());
    }

    private RetrospectiveCommentJpaEntity comment(Retrospective retrospective, Long userId, String content, Instant createdAt) {
        RetrospectiveCommentJpaEntity comment = new RetrospectiveCommentJpaEntity(retrospective.getId(), userId, "홍길동", content);
        ReflectionTestUtils.setField(comment, "createdAt", createdAt);
        return commentRepository.save(comment);
    }

    private void commentLike(RetrospectiveCommentJpaEntity comment, Long userId, Instant createdAt) {
        RetrospectiveCommentLikeJpaEntity like = new RetrospectiveCommentLikeJpaEntity(comment.getId(), userId);
        ReflectionTestUtils.setField(like, "createdAt", createdAt);
        commentLikeRepository.save(like);
    }
}
