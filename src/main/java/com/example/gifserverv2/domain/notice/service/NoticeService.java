package com.example.gifserverv2.domain.notice.service;

import com.example.gifserverv2.domain.notice.dto.request.CreateNoticeRequest;
import com.example.gifserverv2.domain.notice.dto.response.DetailNoticeResponse;
import com.example.gifserverv2.domain.notice.dto.response.GetNoticeTeacherResponse;
import com.example.gifserverv2.domain.notice.dto.response.ListNoticeResponse;
import com.example.gifserverv2.domain.notice.entity.Notice;
import com.example.gifserverv2.domain.notice.exception.NoticeException;
import com.example.gifserverv2.domain.notice.repository.NoticeRepository;
import com.example.gifserverv2.domain.project.entity.Project;
import com.example.gifserverv2.domain.project.repository.ProjectRepository;
import com.example.gifserverv2.domain.user.entity.AdminRole;
import com.example.gifserverv2.domain.user.entity.Role;
import com.example.gifserverv2.domain.user.entity.UserEntity;
import com.example.gifserverv2.domain.user.repository.UserRepository;
import com.example.gifserverv2.global.discord.DiscordMentionRoles;
import com.example.gifserverv2.global.file.FileStorageService;
import com.example.gifserverv2.global.security.AuthenticatedUser;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class NoticeService {

    private static final int TITLE_MAX_LENGTH = 100;
    private static final int CONTENT_MAX_LENGTH = 2000;
    private static final List<Integer> ALL_STUDENT_GRADES = List.of(1, 2);
    private static final String IMAGE_DIR = "notice";
    private static final Set<String> IMAGE_EXTENSIONS = Set.of("png", "jpg", "jpeg", "gif", "webp");
    private static final Comparator<GetNoticeTeacherResponse> TEACHER_ORDER =
            Comparator.comparing(GetNoticeTeacherResponse::name).thenComparing(GetNoticeTeacherResponse::userId);

    private final NoticeRepository noticeRepository;
    private final ProjectRepository projectRepository;
    private final UserRepository userRepository;
    private final NoticeNotifier noticeNotifier;
    private final DiscordMentionRoles discordMentionRoles;
    private final FileStorageService fileStorageService;

    public String uploadImage(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw NoticeException.emptyImage();
        }
        String extension = extensionOf(file.getOriginalFilename());
        if (extension.isEmpty()) {
            throw NoticeException.missingImageExtension();
        }
        if (!IMAGE_EXTENSIONS.contains(extension.toLowerCase(Locale.ROOT))) {
            throw NoticeException.unsupportedImageType();
        }
        return fileStorageService.save(file, IMAGE_DIR);
    }

    @Transactional
    public Long createNotice(AuthenticatedUser user, CreateNoticeRequest request) {
        boolean tagAllTeachers = Boolean.TRUE.equals(request.tagAllTeachers());
        List<Long> taggedTeacherIds = request.taggedTeacherIds() != null ? request.taggedTeacherIds() : List.of();
        if (tagAllTeachers && !taggedTeacherIds.isEmpty()) {
            throw NoticeException.conflictingTeacherTags();
        }
        boolean teacherOnly = Boolean.TRUE.equals(request.teacherOnly());
        if (teacherOnly && (!isEmpty(request.targetGrades()) || !isEmpty(request.targetProjectIds()))) {
            throw NoticeException.teacherOnlyWithStudentTarget();
        }
        List<UserEntity> taggedTeachers = tagAllTeachers
                ? findTaggableTeachers(user.userId())
                : loadTaggedTeachers(user.userId(), taggedTeacherIds);
        List<String> imageUrls = validateImageUrls(request.imageUrls());

        Notice notice = Notice.builder()
                .title(request.title())
                .content(request.content())
                .createdByUserId(user.userId())
                .targetGrades(request.targetGrades() != null ? request.targetGrades() : new ArrayList<>())
                .targetProjectIds(request.targetProjectIds() != null ? request.targetProjectIds() : new ArrayList<>())
                .taggedTeacherIds(new LinkedHashSet<>(taggedTeacherIds))
                .taggedAllTeachers(tagAllTeachers)
                .teacherOnly(teacherOnly)
                .imageUrls(new ArrayList<>(imageUrls))
                .build();

        Notice saved = noticeRepository.save(notice);

        // 공지 채널에는 학생 전체가 있어 선생님 전용 공지와 팀 공지는 보내지 않는다
        if (!teacherOnly && saved.getTargetProjectIds().isEmpty()) {
            noticeNotifier.sendDiscordAfterCommit(saved, resolveMentionRoleIds(saved));
        }
        // 공지 작성은 선생님(ADMIN)과 학생회(USER)만 할 수 있으므로 USER 작성자는 학생회다
        noticeNotifier.notifyTaggedTeachers(saved, taggedTeachers.stream().map(UserEntity::getId).toList(),
                user.userId(), user.name(), user.role() == Role.USER && user.studentCouncil());

        return saved.getId();
    }

    @Transactional(readOnly = true)
    public List<ListNoticeResponse> getAllNotices(AuthenticatedUser viewer) {
        List<Notice> notices = canViewTeacherOnly(viewer)
                ? noticeRepository.findAllByOrderByCreatedAtDesc()
                : noticeRepository.findAllByTeacherOnlyFalseOrderByCreatedAtDesc();
        Map<Long, String> teamNameMap = getTeamNameMap(notices);
        Map<Long, String> teacherNameMap = getTeacherNameMap(notices);

        return notices.stream()
                .map(notice -> ListNoticeResponse.from(notice, resolveTeamNames(notice, teamNameMap),
                        resolveTaggedTeachers(notice, teacherNameMap)))
                .toList();
    }

    @Transactional(readOnly = true)
    public DetailNoticeResponse getNotice(Long noticeId, AuthenticatedUser viewer) {
        // 학생회가 아닌 학생에게는 선생님 전용 공지가 있다는 사실도 알리지 않도록 없는 공지와 같게 응답한다
        Notice notice = noticeRepository.findById(noticeId)
                .filter(n -> !n.isTeacherOnly() || canViewTeacherOnly(viewer))
                .orElseThrow(NoticeException::notFound);

        Map<Long, String> teamNameMap = getTeamNameMap(List.of(notice));
        Map<Long, String> teacherNameMap = getTeacherNameMap(List.of(notice));

        return DetailNoticeResponse.from(notice, resolveTeamNames(notice, teamNameMap),
                resolveTaggedTeachers(notice, teacherNameMap));
    }

    @Transactional(readOnly = true)
    public List<GetNoticeTeacherResponse> getTaggableTeachers(Long requesterId) {
        return findTaggableTeachers(requesterId).stream()
                .map(GetNoticeTeacherResponse::from)
                .toList();
    }

    @Transactional
    public void deleteNotice(Long noticeId) {
        Notice notice = noticeRepository.findById(noticeId)
                .orElseThrow(NoticeException::notFound);
        noticeRepository.delete(notice);
    }

    private static boolean canViewTeacherOnly(AuthenticatedUser viewer) {
        return viewer != null && (viewer.role() == Role.ADMIN
                || (viewer.role() == Role.USER && viewer.studentCouncil()));
    }

    private static boolean isEmpty(List<?> values) {
        return values == null || values.isEmpty();
    }

    private List<String> validateImageUrls(List<String> imageUrls) {
        if (imageUrls == null) {
            return List.of();
        }
        for (String url : imageUrls) {
            if (!fileStorageService.isStoredFileUrl(url)
                    || !IMAGE_EXTENSIONS.contains(extensionOf(url).toLowerCase(Locale.ROOT))) {
                throw NoticeException.invalidImageUrl();
            }
        }
        if (new HashSet<>(imageUrls).size() != imageUrls.size()) {
            throw NoticeException.duplicateImageUrl();
        }
        return imageUrls;
    }

    private static String extensionOf(String filename) {
        if (filename == null) {
            return "";
        }
        int dot = filename.lastIndexOf('.');
        return dot < 0 ? "" : filename.substring(dot + 1);
    }

    private List<UserEntity> findTaggableTeachers(Long requesterId) {
        return userRepository.findAllByAdminRoleIsNotNullAndAdminRoleNotOrderByNameAscIdAsc(AdminRole.VOID).stream()
                .filter(teacher -> !Objects.equals(teacher.getId(), requesterId))
                .toList();
    }

    private List<UserEntity> loadTaggedTeachers(Long authorId, List<Long> taggedTeacherIds) {
        if (new HashSet<>(taggedTeacherIds).size() != taggedTeacherIds.size()) {
            throw NoticeException.duplicateTaggedTeacher();
        }
        if (taggedTeacherIds.contains(authorId)) {
            throw NoticeException.cannotTagSelf();
        }
        if (taggedTeacherIds.isEmpty()) {
            return List.of();
        }

        Map<Long, UserEntity> userMap = userRepository.findAllById(taggedTeacherIds).stream()
                .collect(Collectors.toMap(UserEntity::getId, Function.identity()));
        if (userMap.size() < taggedTeacherIds.size()) {
            throw NoticeException.taggedTeacherNotFound();
        }
        if (userMap.values().stream().anyMatch(u -> !isTaggableTeacher(u))) {
            throw NoticeException.taggedUserNotTeacher();
        }
        return taggedTeacherIds.stream().map(userMap::get).toList();
    }

    private boolean isTaggableTeacher(UserEntity user) {
        return user.getAdminRole() != null && user.getAdminRole() != AdminRole.VOID;
    }

    private Map<Long, String> getTeamNameMap(List<Notice> notices) {
        Set<Long> projectIds = notices.stream()
                .flatMap(n -> n.getTargetProjectIds().stream())
                .collect(Collectors.toSet());

        if (projectIds.isEmpty()) {
            return Map.of();
        }

        return projectRepository.findAllById(projectIds).stream()
                .collect(Collectors.toMap(Project::getId, Project::getTeamName));
    }

    private List<String> resolveTeamNames(Notice notice, Map<Long, String> teamNameMap) {
        return notice.getTargetProjectIds().stream()
                .map(teamNameMap::get)
                .filter(name -> name != null)
                .toList();
    }

    private Map<Long, String> getTeacherNameMap(List<Notice> notices) {
        Set<Long> teacherIds = notices.stream()
                .flatMap(n -> n.getTaggedTeacherIds().stream())
                .collect(Collectors.toSet());

        if (teacherIds.isEmpty()) {
            return Map.of();
        }

        return userRepository.findAllById(teacherIds).stream()
                .collect(Collectors.toMap(UserEntity::getId, UserEntity::getName));
    }

    private List<GetNoticeTeacherResponse> resolveTaggedTeachers(Notice notice, Map<Long, String> teacherNameMap) {
        return notice.getTaggedTeacherIds().stream()
                .filter(teacherNameMap::containsKey)
                .map(id -> new GetNoticeTeacherResponse(id, teacherNameMap.get(id)))
                .sorted(TEACHER_ORDER)
                .toList();
    }

    private List<String> resolveMentionRoleIds(Notice notice) {
        boolean tagsTeachers = notice.isTaggedAllTeachers() || !notice.getTaggedTeacherIds().isEmpty();
        List<Integer> grades;
        if (!notice.getTargetGrades().isEmpty()) {
            grades = notice.getTargetGrades().stream().distinct().sorted().toList();
        } else {
            grades = tagsTeachers ? List.of() : ALL_STUDENT_GRADES;
        }
        List<String> roleIds = new ArrayList<>();
        grades.forEach(grade -> roleIds.addAll(discordMentionRoles.gradeRoleIds(grade)));
        if (tagsTeachers) {
            roleIds.addAll(discordMentionRoles.teacherRoleIds());
        }
        return roleIds;
    }
}
