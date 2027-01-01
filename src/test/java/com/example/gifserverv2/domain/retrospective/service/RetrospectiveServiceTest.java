package com.example.gifserverv2.domain.retrospective.service;

import com.example.gifserverv2.global.file.FileStorageService;
import com.example.gifserverv2.domain.project.entity.Project;
import com.example.gifserverv2.domain.project.entity.ProjectMember;
import com.example.gifserverv2.domain.project.repository.ProjectMemberRepository;
import com.example.gifserverv2.domain.project.repository.ProjectRepository;
import com.example.gifserverv2.domain.retrospective.repository.RetrospectiveRepository;
import com.example.gifserverv2.domain.retrospective.dto.request.CreateRetrospectiveRequest;
import com.example.gifserverv2.domain.retrospective.dto.request.RelatedWorkRequest;
import com.example.gifserverv2.domain.retrospective.dto.request.RetrospectivePatchRequest;
import com.example.gifserverv2.domain.retrospective.dto.request.RetrospectiveSort;
import com.example.gifserverv2.domain.retrospective.dto.response.DetailRetrospectiveResponse;
import com.example.gifserverv2.domain.retrospective.dto.response.ListRetrospectiveResponse;
import com.example.gifserverv2.domain.retrospective.entity.RelatedWorkType;
import com.example.gifserverv2.domain.retrospective.entity.RetrospectiveCategory;
import com.example.gifserverv2.domain.retrospective.entity.RetrospectiveVisibility;
import com.example.gifserverv2.domain.retrospective.exception.RetrospectiveException;
import com.example.gifserverv2.domain.user.entity.ClientRole;
import com.example.gifserverv2.domain.user.entity.Role;
import com.example.gifserverv2.domain.user.entity.UserEntity;
import com.example.gifserverv2.domain.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.data.domain.PageRequest;
import com.example.gifserverv2.domain.user.service.PublicProfileGuard;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;

@DataJpaTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect"
})
@Import({RetrospectiveService.class, PublicProfileGuard.class})
class RetrospectiveServiceTest {

    @Autowired RetrospectiveService service;
    @MockitoBean FileStorageService fileStorageService;
    @Autowired ProjectRepository projectRepository;
    @Autowired ProjectMemberRepository projectMemberRepository;
    @Autowired UserRepository userRepository;
    @Autowired RetrospectiveRepository retrospectiveRepository;

    Long projectId;
    Long authorId;
    Long readerId;

    @BeforeEach
    void setUp() {
        Project project = projectRepository.save(Project.builder().name("GIF").teamName("더모먼트").build());
        projectId = project.getId();
        authorId = userRepository.save(new UserEntity("a@gsm.hs.kr", "홍길동", "2101", Role.USER)).getId();
        readerId = userRepository.save(new UserEntity("b@gsm.hs.kr", "김철수", "2102", Role.USER)).getId();
        projectMemberRepository.save(ProjectMember.builder()
                .project(project).userId(authorId).role(ClientRole.LEADER).part("BE").build());
    }

    private static final String FILES = "https://api.gif.io.kr/files/retrospective/";

    private void givenStoredFiles() {
        given(fileStorageService.isStoredFileUrl(anyString()))
                .willAnswer(invocation -> invocation.<String>getArgument(0).startsWith("https://api.gif.io.kr/files/"));
    }

    private Long createWithThumbnail(String thumbnailUrl) {
        return service.create(authorId, new CreateRetrospectiveRequest(
                RetrospectiveCategory.RETROSPECTIVE, RetrospectiveVisibility.PUBLIC, "회고", "내용", null, null, thumbnailUrl));
    }

    private RetrospectivePatchRequest thumbnailPatch(String thumbnailUrl) {
        return new RetrospectivePatchRequest(null, null, null, null, null, null, thumbnailUrl);
    }

    private String thumbnailOfOnlyItem() {
        return service.getList(authorId, null, null, null, false, true, PageRequest.of(0, 10))
                .getContent().get(0).thumbnailUrl();
    }

    @Test
    void 작성할_때_지정한_썸네일이_목록과_상세에_담긴다() {
        givenStoredFiles();
        Long id = createWithThumbnail(" " + FILES + "a.PNG ");

        assertThat(thumbnailOfOnlyItem()).isEqualTo(FILES + "a.PNG");
        assertThat(service.getDetail(readerId, id).thumbnailUrl()).isEqualTo(FILES + "a.PNG");
    }

    @Test
    void 썸네일을_지정하지_않으면_본문에_이미지가_있어도_null이다() {
        givenStoredFiles();
        service.create(authorId, new CreateRetrospectiveRequest(RetrospectiveCategory.RETROSPECTIVE,
                RetrospectiveVisibility.PUBLIC, "회고", "![a](" + FILES + "a.png)", null, null));

        assertThat(thumbnailOfOnlyItem()).isNull();
    }

    @Test
    void 업로드한_이미지가_아닌_썸네일은_400이고_저장하지_않는다() {
        givenStoredFiles();
        for (String url : List.of("https://example.com/a.png", "https://api.gif.io.kr/files/form/b.pdf", FILES + "c")) {
            assertThatThrownBy(() -> createWithThumbnail(url))
                    .isInstanceOf(RetrospectiveException.class)
                    .hasMessageContaining("썸네일은 활동 기록 이미지 업로드로 받은 이미지 URL만");
        }
        assertThat(retrospectiveRepository.count()).isZero();
    }

    @Test
    void 수정할_때_썸네일을_생략하면_유지하고_빈_문자열이면_지운다() {
        givenStoredFiles();
        Long id = createWithThumbnail(FILES + "a.png");

        service.update(authorId, id, new RetrospectivePatchRequest(null, null, "새 제목", "새 본문", null, null));
        assertThat(thumbnailOfOnlyItem()).isEqualTo(FILES + "a.png");

        service.update(authorId, id, thumbnailPatch(FILES + "b.webp"));
        assertThat(thumbnailOfOnlyItem()).isEqualTo(FILES + "b.webp");

        assertThatThrownBy(() -> service.update(authorId, id, thumbnailPatch("https://example.com/x.png")))
                .isInstanceOf(RetrospectiveException.class);
        assertThat(thumbnailOfOnlyItem()).isEqualTo(FILES + "b.webp");

        service.update(authorId, id, thumbnailPatch(""));
        assertThat(thumbnailOfOnlyItem()).isNull();
    }

    @Test
    void 임시_저장도_썸네일을_지정하고_바꿀_수_있다() {
        givenStoredFiles();
        Long id = service.createDraft(authorId,
                new RetrospectivePatchRequest(null, null, "임시", "본문", null, null, FILES + "a.png"));
        service.updateDraft(authorId, id, thumbnailPatch(FILES + "b.gif"));

        assertThat(service.getMyDrafts(authorId)).extracting(DetailRetrospectiveResponse::thumbnailUrl)
                .containsExactly(FILES + "b.gif");
    }

    private Long createPublic(String title, List<String> tags) {
        return service.create(authorId, new CreateRetrospectiveRequest(
                RetrospectiveCategory.RETROSPECTIVE, RetrospectiveVisibility.PUBLIC, title, "내용", null, tags));
    }

    @Test
    void 다른_사용자의_활동_기록은_그_사람의_공개_기록만_최신순으로_준다() {
        Long older = createPublic("공개 1", List.of());
        Long newer = createPublic("공개 2", List.of());
        service.create(authorId, new CreateRetrospectiveRequest(
                RetrospectiveCategory.RETROSPECTIVE, RetrospectiveVisibility.PRIVATE, "비공개", "내용", null, List.of()));
        service.createDraft(authorId, new RetrospectivePatchRequest(null, null, "임시", "본문", null, null));
        service.create(readerId, new CreateRetrospectiveRequest(
                RetrospectiveCategory.RETROSPECTIVE, RetrospectiveVisibility.PUBLIC, "다른 사람 글", "내용", null, List.of()));

        assertThat(service.getUserList(readerId, authorId, PageRequest.of(0, 10)).getContent())
                .extracting(ListRetrospectiveResponse::id, ListRetrospectiveResponse::isMine)
                .containsExactly(tuple(newer, false), tuple(older, false));
    }

    @Test
    void 본인의_활동_기록을_조회하면_비공개도_주고_임시_저장은_주지_않는다() {
        createPublic("공개", List.of());
        Long privateId = service.create(authorId, new CreateRetrospectiveRequest(
                RetrospectiveCategory.RETROSPECTIVE, RetrospectiveVisibility.PRIVATE, "비공개", "내용", null, List.of()));
        service.createDraft(authorId, new RetrospectivePatchRequest(null, null, "임시", "본문", null, null));

        assertThat(service.getUserList(authorId, authorId, PageRequest.of(0, 10)).getContent())
                .hasSize(2)
                .extracting(ListRetrospectiveResponse::id).contains(privateId);
    }

    @Test
    void 없는_사용자나_선생님의_활동_기록은_404다() {
        Long teacherId = userRepository.save(new UserEntity("t@gsm.hs.kr", "선생님", null, Role.ADMIN)).getId();

        for (Long target : List.of(teacherId, 999_999L)) {
            assertThatThrownBy(() -> service.getUserList(readerId, target, PageRequest.of(0, 10)))
                    .isInstanceOfSatisfying(ResponseStatusException.class,
                            e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
        }
    }

    @Test
    void 목록과_상세_응답에_태그와_팀_정보가_포함된다() {
        Long id = createPublic("회고", List.of("React", " 성능 개선 ", "React"));

        ListRetrospectiveResponse listed = service
                .getList(readerId, null, null, null, false, false, PageRequest.of(0, 10)).getContent().get(0);
        assertThat(listed.tags()).containsExactly("React", "성능 개선");
        assertThat(listed.projectId()).isEqualTo(projectId);
        assertThat(listed.teamName()).isEqualTo("더모먼트");

        DetailRetrospectiveResponse detail = service.getDetail(readerId, id);
        assertThat(detail.tags()).containsExactly("React", "성능 개선");
        assertThat(detail.projectId()).isEqualTo(projectId);
        assertThat(detail.teamName()).isEqualTo("더모먼트");
    }

    @Test
    void 목록과_상세와_다른_사용자_기록과_임시_저장에_조회한_사람이_아닌_작성자의_id가_담긴다() {
        Long id = createPublic("회고", List.of());
        service.createDraft(authorId, new RetrospectivePatchRequest(null, null, "임시", "본문", null, null));

        assertThat(service.getList(readerId, null, null, null, false, false, PageRequest.of(0, 10)).getContent())
                .extracting(ListRetrospectiveResponse::authorId).containsExactly(authorId);
        assertThat(service.getUserList(readerId, authorId, PageRequest.of(0, 10)).getContent())
                .extracting(ListRetrospectiveResponse::authorId).containsExactly(authorId);
        assertThat(service.getDetail(readerId, id).authorId()).isEqualTo(authorId);
        assertThat(service.getMyDrafts(authorId))
                .extracting(DetailRetrospectiveResponse::authorId).containsExactly(authorId);
    }

    @Test
    void 수정_시_tags를_보내면_교체되고_생략하면_유지된다() {
        Long id = createPublic("회고", List.of("React"));

        service.update(authorId, id, new RetrospectivePatchRequest(null, null, "제목 변경", null, null, null));
        assertThat(service.getDetail(authorId, id).tags()).containsExactly("React");

        service.update(authorId, id, new RetrospectivePatchRequest(null, null, null, null, null, List.of("회고")));
        assertThat(service.getDetail(authorId, id).tags()).containsExactly("회고");
    }

    @Test
    void bookmarkedOnly는_내가_북마크한_회고만_반환한다() {
        Long bookmarked = createPublic("북마크한 글", List.of());
        createPublic("북마크 안 한 글", List.of());
        service.toggleBookmark(readerId, bookmarked);

        assertThat(service.getList(readerId, null, null, null, false, false, PageRequest.of(0, 10)).getTotalElements())
                .isEqualTo(2);
        assertThat(service.getList(readerId, null, null, null, true, false, PageRequest.of(0, 10)).getContent())
                .extracting(ListRetrospectiveResponse::id).containsExactly(bookmarked);
        assertThat(service.getList(authorId, null, null, null, true, false, PageRequest.of(0, 10)).getTotalElements())
                .isZero();
    }

    @Test
    void mine은_내가_쓴_회고만_반환하고_목록에_isMine이_포함된다() {
        Long mine = createPublic("내 글", List.of());
        service.create(readerId, new CreateRetrospectiveRequest(
                RetrospectiveCategory.RETROSPECTIVE, RetrospectiveVisibility.PUBLIC, "남의 글", "내용", null, null));

        List<ListRetrospectiveResponse> all = service
                .getList(authorId, null, null, null, false, false, PageRequest.of(0, 10)).getContent();
        assertThat(all).hasSize(2);
        assertThat(all).filteredOn(ListRetrospectiveResponse::isMine)
                .extracting(ListRetrospectiveResponse::id).containsExactly(mine);

        assertThat(service.getList(authorId, null, null, null, false, true, PageRequest.of(0, 10)).getContent())
                .extracting(ListRetrospectiveResponse::id).containsExactly(mine);
    }

    @Test
    void 관련작업_url이_저장되고_응답에_포함된다() {
        Long id = service.create(authorId, new CreateRetrospectiveRequest(
                RetrospectiveCategory.RETROSPECTIVE, RetrospectiveVisibility.PUBLIC, "회고", "내용",
                List.of(new RelatedWorkRequest(RelatedWorkType.PR, 12, "로그인 수정", "https://github.com/org/repo/pull/12"),
                        new RelatedWorkRequest(RelatedWorkType.ISSUE, 3, "url 없음", null)),
                null));

        assertThat(service.getDetail(authorId, id).relatedWorks())
                .extracting(r -> r.url())
                .containsExactly("https://github.com/org/repo/pull/12", null);
    }

    @Test
    void 임시저장_목록에_본문_태그_관련작업_팀_정보가_포함된다() {
        service.createDraft(authorId, new RetrospectivePatchRequest(
                null, null, "임시 제목", "임시 본문",
                List.of(new RelatedWorkRequest(RelatedWorkType.PR, 12, "로그인 개선", "https://github.com/org/repo/pull/12")),
                List.of("초안")));

        List<DetailRetrospectiveResponse> drafts = service.getMyDrafts(authorId);

        assertThat(drafts).hasSize(1);
        DetailRetrospectiveResponse draft = drafts.get(0);
        assertThat(draft.content()).isEqualTo("임시 본문");
        assertThat(draft.tags()).containsExactly("초안");
        assertThat(draft.relatedWorks()).hasSize(1);
        assertThat(draft.relatedWorks().get(0).url()).isEqualTo("https://github.com/org/repo/pull/12");
        assertThat(draft.projectId()).isEqualTo(projectId);
        assertThat(draft.teamName()).isEqualTo("더모먼트");
        assertThat(service.getMyDrafts(readerId)).isEmpty();
    }

    @Test
    void 좋아요_수가_같은_글은_id_내림차순이라_페이지를_나눠도_겹치거나_빠지지_않는다() {
        List<Long> ids = new java.util.ArrayList<>();
        for (int i = 0; i < 12; i++) {
            ids.add(createPublic("글" + i, null));
        }
        List<Long> expected = ids.stream().sorted(java.util.Comparator.reverseOrder()).toList();

        List<Long> paged = new java.util.ArrayList<>();
        for (int page = 0; page < 3; page++) {
            service.getList(readerId, null, null, RetrospectiveSort.LIKE, false, false, PageRequest.of(page, 5))
                    .getContent().forEach(item -> paged.add(item.id()));
        }

        assertThat(paged).containsExactlyElementsOf(expected);
        assertThat(service.getList(readerId, null, null, RetrospectiveSort.BOOKMARK, false, false, PageRequest.of(0, 20))
                .getContent()).extracting(ListRetrospectiveResponse::id).containsExactlyElementsOf(expected);
    }

    @Test
    void 게시된_기록의_제목이나_내용을_공백으로_바꾸면_400이고_바뀌지_않는다() {
        Long id = createPublic("원래 제목", null);

        assertThatThrownBy(() -> service.update(authorId, id, new RetrospectivePatchRequest(null, null, "   ", null, null, null)))
                .isInstanceOf(RetrospectiveException.class)
                .satisfies(e -> assertThat(((RetrospectiveException) e).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));
        assertThatThrownBy(() -> service.update(authorId, id, new RetrospectivePatchRequest(null, null, null, "", null, null)))
                .isInstanceOf(RetrospectiveException.class)
                .satisfies(e -> assertThat(((RetrospectiveException) e).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));

        DetailRetrospectiveResponse detail = service.getDetail(readerId, id);
        assertThat(detail.title()).isEqualTo("원래 제목");
        assertThat(detail.content()).isEqualTo("내용");
    }

    @Test
    void 임시_저장은_제목과_내용을_비워_둘_수_있다() {
        Long draftId = service.createDraft(authorId, new RetrospectivePatchRequest(null, null, "임시", "본문", null, null));

        assertThatCode(() -> service.updateDraft(authorId, draftId, new RetrospectivePatchRequest(null, null, "  ", "", null, null)))
                .doesNotThrowAnyException();
    }

    @Test
    void 요약은_마크다운을_지우고_300자를_넘으면_300자에서_잘라_말줄임표를_붙인다() {
        String longBody = "가".repeat(350);
        Long longId = service.create(authorId, new CreateRetrospectiveRequest(RetrospectiveCategory.RETROSPECTIVE,
                RetrospectiveVisibility.PUBLIC, "긴 글", "## 제목\n**" + longBody + "**", null, null));
        Long shortId = service.create(authorId, new CreateRetrospectiveRequest(RetrospectiveCategory.RETROSPECTIVE,
                RetrospectiveVisibility.PUBLIC, "짧은 글", "# 문제\n새로고침마다 `조회수`가 올라갔다.", null, null));
        Long exactId = service.create(authorId, new CreateRetrospectiveRequest(RetrospectiveCategory.RETROSPECTIVE,
                RetrospectiveVisibility.PUBLIC, "딱 맞는 글", "나".repeat(300), null, null));

        String longSummary = service.getDetail(readerId, longId).summary();
        assertThat(longSummary).isEqualTo("제목 " + "가".repeat(297) + "…");
        assertThat(longSummary).hasSize(301);
        assertThat(retrospectiveRepository.findById(longId).orElseThrow().getSummary()).isEqualTo(longSummary);
        assertThat(service.getDetail(readerId, shortId).summary()).isEqualTo("문제 새로고침마다 조회수가 올라갔다.");
        assertThat(service.getDetail(readerId, exactId).summary()).isEqualTo("나".repeat(300));
    }
}
