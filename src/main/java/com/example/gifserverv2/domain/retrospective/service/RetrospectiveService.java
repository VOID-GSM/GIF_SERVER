package com.example.gifserverv2.domain.retrospective.service;

import com.example.gifserverv2.domain.retrospective.repository.RetrospectiveReportJpaRepository;
import com.example.gifserverv2.domain.retrospective.entity.RetrospectiveReportJpaEntity;
import com.example.gifserverv2.domain.retrospective.dto.request.CreateRetrospectiveReportRequest;
import com.example.gifserverv2.domain.project.entity.Project;
import com.example.gifserverv2.domain.project.entity.ProjectMember;
import com.example.gifserverv2.domain.project.repository.ProjectMemberRepository;
import com.example.gifserverv2.domain.project.repository.ProjectRepository;
import com.example.gifserverv2.domain.engagement.service.LikeUserReader;
import com.example.gifserverv2.domain.retrospective.dto.request.CreateRetrospectiveRequest;
import com.example.gifserverv2.domain.retrospective.dto.request.RelatedWorkRequest;
import com.example.gifserverv2.domain.retrospective.dto.request.RetrospectivePatchRequest;
import com.example.gifserverv2.domain.retrospective.dto.request.RetrospectiveSort;
import com.example.gifserverv2.domain.retrospective.dto.response.AuthorAffiliation;
import com.example.gifserverv2.domain.retrospective.dto.response.BookmarkToggleResponse;
import com.example.gifserverv2.domain.retrospective.dto.response.DetailRetrospectiveResponse;
import com.example.gifserverv2.domain.retrospective.dto.response.GetMyLikedRetrospectivePageResponse;
import com.example.gifserverv2.domain.retrospective.dto.response.GetMyLikedRetrospectiveResponse;
import com.example.gifserverv2.domain.retrospective.dto.response.ListRetrospectiveResponse;
import com.example.gifserverv2.domain.retrospective.entity.Retrospective;
import com.example.gifserverv2.domain.retrospective.entity.RetrospectiveBookmark;
import com.example.gifserverv2.domain.retrospective.entity.RetrospectiveCategory;
import com.example.gifserverv2.domain.retrospective.entity.RetrospectiveRelatedWork;
import com.example.gifserverv2.domain.retrospective.entity.RetrospectiveVisibility;
import com.example.gifserverv2.domain.retrospective.exception.RetrospectiveException;
import com.example.gifserverv2.domain.retrospective.repository.RetrospectiveBookmarkRepository;
import com.example.gifserverv2.domain.retrospective.dto.response.RetrospectiveReaction;
import com.example.gifserverv2.domain.retrospective.repository.RetrospectiveLikeJpaRepository;
import com.example.gifserverv2.domain.retrospective.repository.RetrospectiveLikeWithPost;
import com.example.gifserverv2.domain.retrospective.repository.RetrospectiveCommentJpaRepository;
import com.example.gifserverv2.domain.retrospective.repository.RetrospectiveCommentLikeJpaRepository;
import com.example.gifserverv2.domain.retrospective.repository.RetrospectiveCommentReportJpaRepository;
import com.example.gifserverv2.domain.retrospective.repository.TargetCount;
import com.example.gifserverv2.domain.retrospective.repository.RetrospectiveRepository;
import com.example.gifserverv2.domain.user.entity.UserEntity;
import com.example.gifserverv2.domain.user.repository.UserRepository;
import com.example.gifserverv2.domain.user.service.PublicProfileGuard;
import com.example.gifserverv2.global.file.FileStorageService;
import com.example.gifserverv2.global.file.ImageFileExtensions;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class RetrospectiveService {

    /** 목록 본문 요약 최대 길이. 넘으면 잘라서 "…"를 붙인다. 컬럼 길이(retrospective_post.summary)는 이보다 커야 한다 */
    public static final int SUMMARY_MAX_LENGTH = 300;

    private final RetrospectiveRepository retrospectiveRepository;
    private final RetrospectiveBookmarkRepository retrospectiveBookmarkRepository;
    private final RetrospectiveLikeJpaRepository likeRepository;
    private final RetrospectiveCommentJpaRepository commentRepository;
    private final RetrospectiveCommentLikeJpaRepository commentLikeRepository;
    private final RetrospectiveCommentReportJpaRepository commentReportRepository;
    private final RetrospectiveReportJpaRepository reportRepository;
    private final ProjectMemberRepository projectMemberRepository;
    private final ProjectRepository projectRepository;
    private final UserRepository userRepository;
    private final PublicProfileGuard publicProfileGuard;
    private final FileStorageService fileStorageService;

    @Transactional
    public Long create(Long userId, CreateRetrospectiveRequest request) {
        Retrospective retrospective = Retrospective.builder()
                .userId(userId)
                .title(request.title())
                .content(request.content())
                .summary(summarize(request.content()))
                .thumbnailUrl(validThumbnailUrl(request.thumbnailUrl()))
                .category(request.category())
                .visibility(request.visibility())
                .isDraft(false)
                .relatedWorks(toEntities(request.relatedWorks()))
                .tags(tagsOrEmpty(request.tags()))
                .build();

        return retrospectiveRepository.save(retrospective).getId();
    }

    @Transactional
    public void update(Long userId, Long id, RetrospectivePatchRequest request) {
        Retrospective retrospective = getOwnedOrThrow(id, userId, false);
        // 임시 저장과 같은 요청을 쓰지만, 게시된 기록은 생성처럼 제목·내용을 비울 수 없다 (#398)
        if (request.title() != null && request.title().isBlank()) {
            throw RetrospectiveException.blankTitle();
        }
        if (request.content() != null && request.content().isBlank()) {
            throw RetrospectiveException.blankContent();
        }

        retrospective.applyPatch(
                request.title(),
                request.content(),
                request.category(),
                request.visibility(),
                request.relatedWorks() != null ? toEntities(request.relatedWorks()) : null,
                request.content() != null ? summarize(request.content()) : null,
                normalizeTags(request.tags())
        );
        if (request.thumbnailUrl() != null) {
            retrospective.changeThumbnailUrl(validThumbnailUrl(request.thumbnailUrl()));
        }
    }

    @Transactional
    public void delete(Long userId, Long id) {
        // 삭제하는 동안 새 댓글·좋아요가 들어와 남지 않도록 글 행을 먼저 잠근다
        Retrospective retrospective = requireOwned(retrospectiveRepository.findByIdForUpdate(id), userId, false);
        deleteWithRelations(retrospective);
    }

    /** 기록과 기록에 달린 북마크·좋아요·댓글·신고를 함께 지운다. 기록 행을 잠근 트랜잭션 안에서 부른다. */
    @Transactional
    public void deleteWithRelations(Retrospective retrospective) {
        Long id = retrospective.getId();
        retrospectiveBookmarkRepository.deleteAllByRetrospectiveId(id);
        likeRepository.deleteAllByRetrospectiveId(id);
        commentLikeRepository.deleteAllByRetrospectiveId(id);
        commentReportRepository.deleteAllByRetrospectiveId(id);
        commentRepository.deleteAllByRetrospectiveId(id);
        reportRepository.deleteAllByRetrospectiveId(id);
        retrospectiveRepository.delete(retrospective);
    }

    @Transactional
    public void report(Long userId, Long id, CreateRetrospectiveReportRequest request) {
        Retrospective retrospective = retrospectiveRepository.findByIdForUpdate(id)
                .filter(r -> !r.isDraft() && !r.isHidden() && r.isPublicPost())
                .orElseThrow(RetrospectiveException::notFound);
        if (retrospective.isOwnedBy(userId)) {
            throw RetrospectiveException.cannotReportOwnRetrospective();
        }
        if (reportRepository.existsByRetrospectiveIdAndReporterId(id, userId)) {
            throw RetrospectiveException.alreadyReportedRetrospective();
        }
        String detail = request.detail() == null || request.detail().isBlank() ? null : request.detail().trim();
        reportRepository.save(new RetrospectiveReportJpaEntity(id, userId, request.reason(), detail));
    }

    @Transactional(readOnly = true)
    public Page<ListRetrospectiveResponse> getList(
            Long userId,
            RetrospectiveCategory category,
            String keyword,
            RetrospectiveSort sort,
            boolean bookmarkedOnly,
            boolean mineOnly,
            Pageable pageable
    ) {
        Pageable sorted = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), resolveSort(sort));
        String normalizedKeyword = (keyword == null || keyword.isBlank()) ? null : keyword.trim();

        Page<Retrospective> retrospectives = retrospectiveRepository.search(
                userId, RetrospectiveVisibility.PUBLIC, category, normalizedKeyword, bookmarkedOnly, mineOnly, sorted
        );
        return toListPage(userId, retrospectives);
    }

    /**
     * 다른 사용자 프로필의 활동 기록. 공개 기록만 최신순으로 주고, 본인이 조회하면 mine=true 목록처럼 비공개도 준다.
     */
    @Transactional(readOnly = true)
    public Page<ListRetrospectiveResponse> getUserList(Long viewerId, Long authorId, Pageable pageable) {
        publicProfileGuard.requireVisibleUser(authorId);
        Pageable sorted = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), resolveSort(null));
        Page<Retrospective> retrospectives = authorId.equals(viewerId)
                ? retrospectiveRepository.findAllByUserIdAndIsDraftFalse(authorId, sorted)
                : retrospectiveRepository.findAllByUserIdAndIsDraftFalseAndHiddenFalseAndVisibility(authorId, RetrospectiveVisibility.PUBLIC, sorted);
        return toListPage(viewerId, retrospectives);
    }

    /** 마이페이지의 좋아요한 기록. 좋아요 누른 최신순이고, 지금 볼 수 없는 기록은 목록과 같은 기준으로 뺀다. */
    @Transactional(readOnly = true)
    public GetMyLikedRetrospectivePageResponse getMyLikedList(Long userId, int page, int size) {
        Page<RetrospectiveLikeWithPost> rows = likeRepository.findMine(
                userId, RetrospectiveVisibility.PUBLIC, LikeUserReader.pageOf(page, size));
        Map<Long, ListRetrospectiveResponse> responses = toListResponses(userId,
                rows.map(RetrospectiveLikeWithPost::retrospective).getContent());
        return GetMyLikedRetrospectivePageResponse.from(rows.map(row -> new GetMyLikedRetrospectiveResponse(
                responses.get(row.retrospective().getId()), row.like().getCreatedAt())));
    }

    private Page<ListRetrospectiveResponse> toListPage(Long userId, Page<Retrospective> retrospectives) {
        Map<Long, ListRetrospectiveResponse> responses = toListResponses(userId, retrospectives.getContent());
        return retrospectives.map(r -> responses.get(r.getId()));
    }

    private Map<Long, ListRetrospectiveResponse> toListResponses(Long userId, List<Retrospective> retrospectives) {
        List<Long> authorIds = authorIds(retrospectives);
        Map<Long, AuthorAffiliation> affiliationMap = getAuthorAffiliationMap(authorIds);
        Map<Long, String> userNameMap = getUserNameMap(authorIds);
        Set<Long> bookmarkedIds = getBookmarkedIds(userId, ids(retrospectives));
        Map<Long, RetrospectiveReaction> reactions = getReactions(userId, ids(retrospectives));

        return retrospectives.stream().collect(Collectors.toMap(Retrospective::getId, r -> ListRetrospectiveResponse.from(
                r,
                affiliationMap.getOrDefault(r.getUserId(), AuthorAffiliation.empty()),
                userNameMap.get(r.getUserId()),
                bookmarkedIds.contains(r.getId()),
                r.isOwnedBy(userId),
                reactions.get(r.getId())
        )));
    }

    @Transactional(readOnly = true)
    public DetailRetrospectiveResponse getDetail(Long userId, Long id) {
        Retrospective retrospective = retrospectiveRepository.findById(id)
                .filter(r -> !r.isDraft())
                .filter(r -> !r.isHidden() || r.isOwnedBy(userId))
                .orElseThrow(RetrospectiveException::notFound);

        if (!retrospective.isPublicPost() && !retrospective.isOwnedBy(userId)) {
            throw RetrospectiveException.accessDenied();
        }

        return toDetailResponse(retrospective, userId);
    }

    @Transactional
    public BookmarkToggleResponse toggleBookmark(Long userId, Long id) {
        // 북마크 수를 동시에 바꾸지 않도록, 같은 사용자의 연타가 앞선 토글 결과를 읽도록 글 행을 잠근다
        Retrospective retrospective = retrospectiveRepository.findByIdForUpdate(id)
                .filter(r -> !r.isDraft() && !r.isHidden())
                .orElseThrow(RetrospectiveException::notFound);

        if (!retrospective.isPublicPost()) {
            throw RetrospectiveException.accessDenied();
        }
        if (retrospective.isOwnedBy(userId)) {
            throw RetrospectiveException.cannotBookmarkOwn();
        }

        Optional<RetrospectiveBookmark> existing = retrospectiveBookmarkRepository.findByRetrospectiveIdAndUserId(id, userId);
        boolean nowBookmarked;
        if (existing.isPresent()) {
            retrospectiveBookmarkRepository.delete(existing.get());
            retrospective.decreaseBookmarkCount();
            nowBookmarked = false;
        } else {
            retrospectiveBookmarkRepository.save(RetrospectiveBookmark.builder()
                    .retrospectiveId(id)
                    .userId(userId)
                    .build());
            retrospective.increaseBookmarkCount();
            nowBookmarked = true;
        }

        return new BookmarkToggleResponse(retrospective.getBookmarkCount(), nowBookmarked);
    }

    @Transactional
    public Long createDraft(Long userId, RetrospectivePatchRequest request) {
        Retrospective draft = Retrospective.builder()
                .userId(userId)
                .title(request.title())
                .content(request.content())
                .summary(request.content() != null ? summarize(request.content()) : null)
                .thumbnailUrl(validThumbnailUrl(request.thumbnailUrl()))
                .category(request.category())
                .visibility(request.visibility() != null ? request.visibility() : RetrospectiveVisibility.PRIVATE)
                .isDraft(true)
                .relatedWorks(toEntities(request.relatedWorks()))
                .tags(tagsOrEmpty(request.tags()))
                .build();

        return retrospectiveRepository.save(draft).getId();
    }

    @Transactional
    public void updateDraft(Long userId, Long id, RetrospectivePatchRequest request) {
        Retrospective draft = getOwnedOrThrow(id, userId, true);

        draft.applyPatch(
                request.title(),
                request.content(),
                request.category(),
                request.visibility(),
                request.relatedWorks() != null ? toEntities(request.relatedWorks()) : null,
                request.content() != null ? summarize(request.content()) : null,
                normalizeTags(request.tags())
        );
        if (request.thumbnailUrl() != null) {
            draft.changeThumbnailUrl(validThumbnailUrl(request.thumbnailUrl()));
        }
    }

    @Transactional(readOnly = true)
    public List<DetailRetrospectiveResponse> getMyDrafts(Long userId) {
        List<Retrospective> drafts = retrospectiveRepository.findAllByIsDraftTrueAndUserIdOrderByUpdatedAtDesc(userId);
        AuthorAffiliation affiliation = getAuthorAffiliation(userId);
        String userName = getUserName(userId);

        return drafts.stream()
                .map(r -> DetailRetrospectiveResponse.from(r, affiliation, userName, false, true, RetrospectiveReaction.empty()))
                .toList();
    }

    @Transactional
    public void deleteDraft(Long userId, Long id) {
        Retrospective draft = getOwnedOrThrow(id, userId, true);
        retrospectiveRepository.delete(draft);
    }

    private Retrospective getOwnedOrThrow(Long id, Long userId, boolean expectDraft) {
        return requireOwned(retrospectiveRepository.findById(id), userId, expectDraft);
    }

    private static Retrospective requireOwned(Optional<Retrospective> found, Long userId, boolean expectDraft) {
        Retrospective retrospective = found
                .filter(r -> r.isDraft() == expectDraft)
                .orElseThrow(expectDraft ? RetrospectiveException::draftNotFound : RetrospectiveException::notFound);

        if (!retrospective.isOwnedBy(userId)) {
            throw RetrospectiveException.forbidden();
        }
        return retrospective;
    }

    private DetailRetrospectiveResponse toDetailResponse(Retrospective retrospective, Long viewerId) {
        AuthorAffiliation affiliation = getAuthorAffiliation(retrospective.getUserId());
        String authorName = getUserName(retrospective.getUserId());
        boolean isBookmarked = retrospectiveBookmarkRepository.existsByRetrospectiveIdAndUserId(retrospective.getId(), viewerId);
        boolean isMine = retrospective.isOwnedBy(viewerId);

        return DetailRetrospectiveResponse.from(retrospective, affiliation, authorName, isBookmarked, isMine,
                getReactions(viewerId, List.of(retrospective.getId())).get(retrospective.getId()));
    }

    private Sort resolveSort(RetrospectiveSort sort) {
        RetrospectiveSort effective = sort != null ? sort : RetrospectiveSort.LATEST;
        return switch (effective) {
            // 값이 같은 글이 페이지마다 겹치거나 빠지지 않게 id 를 보조 키로 둔다 (#398)
            case LATEST -> Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));
            case OLDEST -> Sort.by(Sort.Order.asc("createdAt"), Sort.Order.asc("id"));
            case LIKE, BOOKMARK -> Sort.by(Sort.Order.desc("likeCount"), Sort.Order.desc("id"));
        };
    }

    private List<RetrospectiveRelatedWork> toEntities(List<RelatedWorkRequest> requests) {
        if (requests == null) {
            return new ArrayList<>();
        }
        return requests.stream()
                .map(r -> RetrospectiveRelatedWork.builder()
                        .type(r.type())
                        .number(r.number())
                        .title(r.title())
                        .url(r.url() == null || r.url().isBlank() ? null : r.url().trim())
                        .build())
                .collect(Collectors.toCollection(ArrayList::new));
    }

    /** null이면 null 유지(Patch에서 "변경 없음"), 값이 있으면 공백 제거 + 중복 제거 */
    private List<String> normalizeTags(List<String> tags) {
        if (tags == null) {
            return null;
        }
        return tags.stream()
                .map(String::trim)
                .filter(t -> !t.isEmpty())
                .distinct()
                .collect(Collectors.toCollection(ArrayList::new));
    }

    private List<String> tagsOrEmpty(List<String> tags) {
        List<String> normalized = normalizeTags(tags);
        return normalized != null ? normalized : new ArrayList<>();
    }

    /** 기존 글의 요약을 다시 만들 때(SchemaPatchRunner)도 같은 결과가 나오도록 공개한다 (#534) */
    public static String summarize(String content) {
        if (content == null) {
            return null;
        }
        String plain = content
                .replaceAll("(?m)^#{1,6}\\s*", "")
                .replaceAll("[*_`>]", "")
                .replaceAll("!?\\[[^]]*]\\([^)]*\\)", "")
                .replaceAll("\\s+", " ")
                .trim();
        if (plain.length() <= SUMMARY_MAX_LENGTH) {
            return plain;
        }
        return plain.substring(0, SUMMARY_MAX_LENGTH).trim() + "…";
    }

    private String validThumbnailUrl(String thumbnailUrl) {
        if (thumbnailUrl == null || thumbnailUrl.isBlank()) {
            return null;
        }
        String url = thumbnailUrl.strip();
        if (!fileStorageService.isStoredFileUrl(url) || !ImageFileExtensions.isImage(url)) {
            throw RetrospectiveException.invalidThumbnailUrl();
        }
        return url;
    }

    private List<Long> authorIds(List<Retrospective> retrospectives) {
        return retrospectives.stream().map(Retrospective::getUserId).distinct().toList();
    }

    private List<Long> ids(List<Retrospective> retrospectives) {
        return retrospectives.stream().map(Retrospective::getId).toList();
    }

    private AuthorAffiliation getAuthorAffiliation(Long userId) {
        return getAuthorAffiliationMap(List.of(userId)).getOrDefault(userId, AuthorAffiliation.empty());
    }

    private Map<Long, AuthorAffiliation> getAuthorAffiliationMap(List<Long> userIds) {
        if (userIds.isEmpty()) {
            return Map.of();
        }

        List<ProjectMember> members = projectMemberRepository.findAllByUserIdIn(userIds);
        Map<Long, ProjectMember> memberByUserId = members.stream()
                .collect(Collectors.toMap(ProjectMember::getUserId, m -> m, (a, b) -> a));

        Set<Long> projectIds = members.stream()
                .map(m -> m.getProject().getId())
                .collect(Collectors.toSet());
        Map<Long, Project> projectById = projectRepository.findAllById(projectIds).stream()
                .collect(Collectors.toMap(Project::getId, p -> p));

        Map<Long, AuthorAffiliation> result = new HashMap<>();
        for (Long userId : userIds) {
            ProjectMember member = memberByUserId.get(userId);
            if (member == null) {
                result.put(userId, AuthorAffiliation.empty());
                continue;
            }
            Project project = projectById.get(member.getProject().getId());
            result.put(userId, new AuthorAffiliation(
                    project != null ? project.getGrade() : null,
                    project != null ? project.getClassNo() : null,
                    project != null ? project.getTeamNo() : null,
                    member.getPart(),
                    project != null ? project.getId() : null,
                    project != null ? project.getTeamName() : null
            ));
        }
        return result;
    }

    private String getUserName(Long userId) {
        return userRepository.findById(userId)
                .map(UserEntity::getName)
                .orElse(null);
    }

    private Map<Long, String> getUserNameMap(List<Long> userIds) {
        if (userIds.isEmpty()) {
            return Map.of();
        }
        return userRepository.findAllById(userIds).stream()
                .collect(Collectors.toMap(UserEntity::getId, UserEntity::getName));
    }

    private Map<Long, RetrospectiveReaction> getReactions(Long userId, List<Long> retrospectiveIds) {
        if (retrospectiveIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, Long> likeCounts = toCountMap(likeRepository.countByRetrospectiveIdIn(retrospectiveIds));
        Map<Long, Long> commentCounts = toCountMap(commentRepository.countVisibleByRetrospectiveIdIn(retrospectiveIds));
        Set<Long> likedIds = new HashSet<>(likeRepository.findLikedRetrospectiveIds(userId, retrospectiveIds));
        return retrospectiveIds.stream().collect(Collectors.toMap(id -> id, id -> new RetrospectiveReaction(
                likeCounts.getOrDefault(id, 0L), likedIds.contains(id), commentCounts.getOrDefault(id, 0L))));
    }

    private static Map<Long, Long> toCountMap(List<TargetCount> counts) {
        return counts.stream().collect(Collectors.toMap(TargetCount::getTargetId, TargetCount::getTotal));
    }

    private Set<Long> getBookmarkedIds(Long userId, List<Long> retrospectiveIds) {
        if (retrospectiveIds.isEmpty()) {
            return Set.of();
        }
        return retrospectiveBookmarkRepository.findAllByUserIdAndRetrospectiveIdIn(userId, retrospectiveIds).stream()
                .map(RetrospectiveBookmark::getRetrospectiveId)
                .collect(Collectors.toSet());
    }
}