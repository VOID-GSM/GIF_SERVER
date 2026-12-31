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

    private Long createWithContent(String content) {
        return service.create(authorId, new CreateRetrospectiveRequest(
                RetrospectiveCategory.RETROSPECTIVE, RetrospectiveVisibility.PUBLIC, "회고", content, null, null));
    }

    private String thumbnailOfOnlyItem() {
        return service.getList(authorId, null, null, null, false, true, PageRequest.of(0, 10))
                .getContent().get(0).thumbnailUrl();
    }

    @Test
    void 본문의_첫_업로드_이미지가_목록_썸네일이_된다() {
        givenStoredFiles();
        createWithContent("""
                외부 이미지 ![a](https://example.com/a.png)
                업로드한 pdf ![b](https://api.gif.io.kr/files/form/b.pdf)
                ```
                ![c](https://api.gif.io.kr/files/retrospective/code.png)
                ```
                인라인 `![d](https://api.gif.io.kr/files/retrospective/inline.png)`
                ![첫 이미지](https://api.gif.io.kr/files/retrospective/first.png "제목")
                ![둘째](https://api.gif.io.kr/files/retrospective/second.jpg)
                """);

        assertThat(thumbnailOfOnlyItem()).isEqualTo(FILES + "first.png");
    }

    @Test
    void 업로드_이미지가_없으면_썸네일은_null이다() {
        givenStoredFiles();
        createWithContent("이미지 없는 본문 [링크](https://api.gif.io.kr/files/retrospective/a.png)");

        assertThat(thumbnailOfOnlyItem()).isNull();
    }

    @Test
    void 본문을_수정하면_썸네일을_다시_정하고_본문을_생략하면_유지한다() {
        givenStoredFiles();
        Long id = createWithContent("![a](" + FILES + "a.png)");

        service.update(authorId, id, new RetrospectivePatchRequest(null, null, "새 제목", null, null, null));
        assertThat(thumbnailOfOnlyItem()).isEqualTo(FILES + "a.png");

        service.update(authorId, id, new RetrospectivePatchRequest(null, null, null, "![b](<" + FILES + "b.webp>)", null, null));
        assertThat(thumbnailOfOnlyItem()).isEqualTo(FILES + "b.webp");

        service.update(authorId, id, new RetrospectivePatchRequest(null, null, null, "이미지를 지운 본문", null, null));
        assertThat(thumbnailOfOnlyItem()).isNull();
    }

    @Test
    void 임시_저장도_본문으로_썸네일을_정한다() {
        givenStoredFiles();
        Long id = service.createDraft(authorId, new RetrospectivePatchRequest(null, null, "임시", "![a](" + FILES + "a.png)", null, null));
        service.updateDraft(authorId, id, new RetrospectivePatchRequest(null, null, null, "![b](" + FILES + "b.gif)", null, null));

        assertThat(service.getMyDrafts(authorId)).hasSize(1);
        assertThat(retrospectiveRepository.findById(id).orElseThrow().getThumbnailUrl()).isEqualTo(FILES + "b.gif");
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
    void 북마크_수가_같은_글은_id_내림차순이라_페이지를_나눠도_겹치거나_빠지지_않는다() {
        List<Long> ids = new java.util.ArrayList<>();
        for (int i = 0; i < 12; i++) {
            ids.add(createPublic("글" + i, null));
        }
        List<Long> expected = ids.stream().sorted(java.util.Comparator.reverseOrder()).toList();

        List<Long> paged = new java.util.ArrayList<>();
        for (int page = 0; page < 3; page++) {
            service.getList(readerId, null, null, RetrospectiveSort.BOOKMARK, false, false, PageRequest.of(page, 5))
                    .getContent().forEach(item -> paged.add(item.id()));
        }

        assertThat(paged).containsExactlyElementsOf(expected);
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
}
