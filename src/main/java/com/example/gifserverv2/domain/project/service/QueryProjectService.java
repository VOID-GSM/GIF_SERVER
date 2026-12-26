package com.example.gifserverv2.domain.project.service;

import com.example.gifserverv2.domain.engagement.entity.ProjectViewCount;
import com.example.gifserverv2.domain.engagement.repository.ProjectCommentRepository;
import com.example.gifserverv2.domain.engagement.repository.ProjectLikeRepository;
import com.example.gifserverv2.domain.engagement.repository.ProjectViewCountRepository;
import com.example.gifserverv2.domain.project.dto.response.DetailProjectResponse;
import com.example.gifserverv2.domain.project.dto.response.ListProjectResponse;
import com.example.gifserverv2.domain.project.dto.response.LocalizedNames;
import com.example.gifserverv2.domain.project.dto.response.LocalizedText;
import com.example.gifserverv2.domain.project.dto.response.PublicDetailProjectResponse;
import com.example.gifserverv2.domain.project.dto.response.UserSearchResponse;
import com.example.gifserverv2.domain.project.entity.NameTranslationJpaEntity;
import com.example.gifserverv2.domain.project.entity.NameTranslationKind;
import com.example.gifserverv2.domain.project.entity.Project;
import com.example.gifserverv2.domain.project.entity.ProjectMember;
import com.example.gifserverv2.domain.project.event.ProjectNameTranslationRequestedEvent;
import com.example.gifserverv2.domain.project.event.ProjectNameTranslationRequestedEvent.Name;
import com.example.gifserverv2.domain.project.event.ProjectTranslationRequestedEvent;
import com.example.gifserverv2.domain.project.exception.ProjectException;
import com.example.gifserverv2.domain.project.repository.NameTranslationJpaRepository;
import com.example.gifserverv2.domain.project.repository.ProjectMemberRepository;
import com.example.gifserverv2.domain.project.repository.ProjectRepository;
import com.example.gifserverv2.domain.project.repository.UserSearchRepository;
import com.example.gifserverv2.domain.user.entity.UserEntity;
import com.example.gifserverv2.domain.user.repository.UserRepository;
import com.example.gifserverv2.global.i18n.Language;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class QueryProjectService {

    private final ProjectRepository projectRepository;
    private final ProjectMemberRepository projectMemberRepository;
    private final UserSearchRepository userSearchRepository;
    private final UserRepository userRepository;
    private final ProjectLikeRepository likeRepository;
    private final ProjectViewCountRepository viewCountRepository;
    private final ProjectCommentRepository commentRepository;
    private final NameTranslationJpaRepository nameTranslationRepository;
    private final ApplicationEventPublisher eventPublisher;

    private static final int USER_SEARCH_LIMIT = 20;

    @Transactional(readOnly = true)
    public List<UserSearchResponse> searchUsers(String keyword) {
        String trimmed = keyword == null ? "" : keyword.trim();
        if (trimmed.isEmpty()) {
            return List.of();
        }
        List<UserEntity> users = userSearchRepository.searchStudents(trimmed, PageRequest.of(0, USER_SEARCH_LIMIT));
        if (users.isEmpty()) {
            return List.of();
        }

        List<Long> userIds = users.stream().map(UserEntity::getId).toList();
        Set<Long> userIdsWithTeam = projectMemberRepository.findAllByUserIdIn(userIds).stream()
                .map(ProjectMember::getUserId)
                .collect(Collectors.toSet());

        return users.stream()
                .map(user -> UserSearchResponse.from(user, userIdsWithTeam.contains(user.getId())))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<ListProjectResponse> getAllProjects(Long userId) {
        return toListResponses(projectRepository.findAll(), userId);
    }

    @Transactional(readOnly = true)
    public List<ListProjectResponse> getMyProjects(Long userId) {
        List<Project> projects = projectMemberRepository.findAllByUserId(userId).stream()
                .map(ProjectMember::getProject)
                .toList();
        return toListResponses(projects, userId);
    }

    // userId 가 null 이면 비로그인 요청이다. (좋아요 여부는 항상 false)
    @Transactional(readOnly = true)
    public List<ListProjectResponse> getProjectsByGrade(Integer grade, Long userId) {
        if (grade == null) return getAllProjects(userId);
        return toListResponses(projectRepository.findByGrade(grade), userId);
    }

    /**
     * 프로젝트명·팀명 검색. 대소문자를 구분하지 않는 부분 일치이고, grade 는 getProjectsByGrade 와 같은 규칙이다.
     * userId 가 null 이면 비로그인 요청이다 (#413)
     */
    @Transactional(readOnly = true)
    public List<ListProjectResponse> searchProjects(String keyword, Integer grade, Long userId) {
        String trimmed = keyword == null ? "" : keyword.trim();
        if (trimmed.isEmpty()) {
            throw ProjectException.blankSearchKeyword();
        }
        String pattern = "%" + escapeLike(trimmed.toLowerCase(Locale.ROOT)) + "%";
        return toListResponses(projectRepository.search(pattern, grade), userId);
    }

    // 검색어의 %, _ 가 와일드카드로 동작하지 않게 한다. 이스케이프 문자는 쿼리의 ESCAPE '!' 와 같다
    private static String escapeLike(String value) {
        return value.replace("!", "!!").replace("%", "!%").replace("_", "!_");
    }

    @Transactional(readOnly = true)
    public DetailProjectResponse getProject(Long projectId, Long userId, Language lang) {
        Project project = getProjectOrThrow(projectId);
        LocalizedText description = localizedDescription(project, lang);
        Map<Long, UserEntity> memberUsers = findMemberUsers(project);
        return DetailProjectResponse.from(
                project,
                description,
                localizedNames(project, memberUsers, lang),
                memberUsers,
                likeRepository.countByProjectId(projectId),
                likeRepository.existsByProjectIdAndUserId(projectId, userId),
                currentViews(projectId),
                commentRepository.countByProjectIdAndHiddenFalseAndDeletedAtIsNull(projectId)
        );
    }

    // 비로그인/외부 사용자용 상세. 학번은 응답에 담지 않는다.
    @Transactional(readOnly = true)
    public PublicDetailProjectResponse getPublicProject(Long projectId, Long userId, Language lang) {
        Project project = getProjectOrThrow(projectId);
        boolean liked = userId != null && likeRepository.existsByProjectIdAndUserId(projectId, userId);
        LocalizedText description = localizedDescription(project, lang);
        Map<Long, UserEntity> memberUsers = findMemberUsers(project);
        return PublicDetailProjectResponse.from(
                project,
                description,
                localizedNames(project, memberUsers, lang),
                memberUsers,
                likeRepository.countByProjectId(projectId),
                liked,
                currentViews(projectId),
                commentRepository.countByProjectIdAndHiddenFalseAndDeletedAtIsNull(projectId)
        );
    }

    // 일본어 번역이 아직 없으면(기존 프로젝트·번역 실패) 원문을 주고, 번역은 뒤에서 만들어 둔다.
    private LocalizedText localizedDescription(Project project, Language lang) {
        String description = project.getDescription();
        if (lang != Language.JA || description == null || description.isBlank()) {
            return LocalizedText.original(description);
        }
        String translated = project.currentDescriptionJa();
        if (translated != null) {
            return LocalizedText.translated(translated);
        }
        eventPublisher.publishEvent(new ProjectTranslationRequestedEvent(project.getId()));
        return LocalizedText.original(description);
    }

    // 일본어 표기가 아직 없는 이름은 원문을 주고, 표기는 뒤에서 만들어 둔다. 한글이 없는 이름은 원문 그대로 쓴다.
    private LocalizedNames localizedNames(Project project, Map<Long, UserEntity> memberUsers, Language lang) {
        if (lang != Language.JA) {
            return LocalizedNames.original(project);
        }

        Map<String, Name> candidates = new LinkedHashMap<>();
        addCandidate(candidates, NameTranslationKind.TITLE, project.getName());
        addCandidate(candidates, NameTranslationKind.TITLE, project.getTeamName());
        for (ProjectMember member : project.getMembers()) {
            UserEntity user = memberUsers.get(member.getUserId());
            if (user != null) {
                addCandidate(candidates, NameTranslationKind.PERSON, user.getName());
            }
        }
        if (candidates.isEmpty()) {
            return LocalizedNames.original(project);
        }

        Map<String, String> found = nameTranslationRepository.findAllBySourceHashIn(candidates.keySet()).stream()
                .filter(saved -> {
                    Name name = candidates.get(saved.getSourceHash());
                    return name != null && saved.matches(name.kind(), name.source());
                })
                .collect(Collectors.toMap(NameTranslationJpaEntity::getSourceHash,
                        NameTranslationJpaEntity::getTranslatedJa, (first, second) -> first));

        List<Name> missing = candidates.entrySet().stream()
                .filter(entry -> !found.containsKey(entry.getKey()))
                .map(Map.Entry::getValue)
                .toList();
        if (!missing.isEmpty()) {
            eventPublisher.publishEvent(new ProjectNameTranslationRequestedEvent(project.getId(), missing));
        }

        Map<Long, String> memberNames = new HashMap<>();
        memberUsers.forEach((userId, user) -> {
            String ja = translatedOrNull(found, NameTranslationKind.PERSON, user.getName());
            if (ja != null) {
                memberNames.put(userId, ja);
            }
        });
        return new LocalizedNames(
                translatedOrOriginal(found, NameTranslationKind.TITLE, project.getName()),
                translatedOrOriginal(found, NameTranslationKind.TITLE, project.getTeamName()),
                memberNames);
    }

    private static void addCandidate(Map<String, Name> candidates, NameTranslationKind kind, String source) {
        if (NameTranslationJpaEntity.isTranslatable(source)) {
            candidates.putIfAbsent(NameTranslationJpaEntity.sourceHash(kind, source), new Name(kind, source));
        }
    }

    private static String translatedOrOriginal(Map<String, String> found, NameTranslationKind kind, String source) {
        String ja = translatedOrNull(found, kind, source);
        return ja != null ? ja : source;
    }

    private static String translatedOrNull(Map<String, String> found, NameTranslationKind kind, String source) {
        if (!NameTranslationJpaEntity.isTranslatable(source)) {
            return null;
        }
        return found.get(NameTranslationJpaEntity.sourceHash(kind, source));
    }

    private Map<Long, UserEntity> findMemberUsers(Project project) {
        List<Long> memberIds = project.getMembers().stream()
                .map(ProjectMember::getUserId)
                .toList();
        return userRepository.findAllById(memberIds).stream()
                .collect(Collectors.toMap(UserEntity::getId, u -> u));
    }

    // 조회 기록이 아직 없는 프로젝트는 0으로 처리
    private long currentViews(Long projectId) {
        return viewCountRepository.findById(projectId).map(ProjectViewCount::getViews).orElse(0L);
    }

    private List<ListProjectResponse> toListResponses(List<Project> projects, Long userId) {
        if (projects.isEmpty()) {
            return List.of();
        }

        List<Long> projectIds = projects.stream().map(Project::getId).toList();
        Map<Long, Long> likeCounts = likeRepository.countByProjectIdIn(projectIds).stream()
                .collect(Collectors.toMap(ProjectLikeRepository.ProjectLikeCount::getProjectId,
                        ProjectLikeRepository.ProjectLikeCount::getLikeCount));
        // 비로그인이면 좋아요 여부 조회를 건너뛴다.
        Set<Long> likedProjectIds = userId == null
                ? Set.of()
                : new HashSet<>(likeRepository.findLikedProjectIds(userId, projectIds));
        // 프로젝트마다 따로 조회하지 않고 쿼리 1번으로 전체를 가져온다 (N+1 방지)
        Map<Long, Long> viewCounts = viewCountRepository.findAllById(projectIds).stream()
                .collect(Collectors.toMap(ProjectViewCount::getProjectId, ProjectViewCount::getViews));
        Map<Long, Long> commentCounts = commentRepository.countByProjectIdIn(projectIds).stream()
                .collect(Collectors.toMap(ProjectCommentRepository.ProjectCommentCount::getProjectId,
                        ProjectCommentRepository.ProjectCommentCount::getCommentCount));

        return projects.stream()
                .map(p -> ListProjectResponse.from(
                        p,
                        likeCounts.getOrDefault(p.getId(), 0L),
                        likedProjectIds.contains(p.getId()),
                        viewCounts.getOrDefault(p.getId(), 0L),
                        commentCounts.getOrDefault(p.getId(), 0L)))
                .toList();
    }

    @Transactional(readOnly = true)
    public Project getProjectOrThrow(Long projectId) {
        return projectRepository.findById(projectId)
                .orElseThrow(ProjectException::notFound);
    }
}